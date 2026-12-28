package com.kingzcheung.xime.ui.settings

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.*
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.clipboard.sync.DeviceHost
import com.kingzcheung.xime.clipboard.sync.HostedDevice
import com.kingzcheung.xime.clipboard.sync.LanSyncPeerRow
import com.kingzcheung.xime.clipboard.sync.PeerSyncEvent
import com.kingzcheung.xime.clipboard.sync.WindowsDevices
import com.kingzcheung.xime.clipboard.sync.WindowsPairingConfirmation
import com.kingzcheung.xime.clipboard.sync.WindowsPeer
import com.kingzcheung.xime.clipboard.sync.formatSyncTime
import com.kingzcheung.xime.clipboard.sync.mergeLanSyncPeerRows
import com.kingzcheung.xime.settings.SettingsPreferences

@Composable
fun WindowsDevicesPanel() {
    val context = LocalContext.current
    val devices by WindowsDevices.nearby.collectAsState()
    val status by WindowsDevices.status.collectAsState()
    val paired by WindowsDevices.paired.collectAsState()
    val saved by WindowsDevices.saved.collectAsState()
    val reachable by WindowsDevices.reachable.collectAsState()
    val pushStates by WindowsDevices.pushStates.collectAsState()
    val lastErrors by WindowsDevices.lastErrorsState.collectAsState()
    val syncEvents by WindowsDevices.peerSyncEvents.collectAsState()
    val lastSyncEvent by WindowsDevices.lastSyncEvent.collectAsState()
    val confirmation by WindowsDevices.confirmation.collectAsState()
    val hostEnabled by DeviceHost.enabled.collectAsState()
    val hostDevices by DeviceHost.devices.collectAsState()
    val hostOffer by DeviceHost.offer.collectAsState()
    val hostStatus by DeviceHost.status.collectAsState()
    val listeningPort by DeviceHost.listeningPort.collectAsState()
    val customDeviceName by DeviceHost.customDeviceName.collectAsState()
    val introduceNote by WindowsDevices.introduceNote.collectAsState()
    val defaultDeviceName = remember(context) { DeviceHost.defaultDeviceName() }
    val localDeviceName = customDeviceName.ifBlank { defaultDeviceName }
    var scanning by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun isEnabled() = SettingsPreferences.isClipboardSyncEnabled(context) &&
        SettingsPreferences.getClipboardSyncPluginId(context) == WindowsDevices.ID
    var enabled by remember { mutableStateOf(isEnabled()) }
    DisposableEffect(context) {
        WindowsDevices.initialize(context)
        WindowsDevices.enterSettings()
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> enabled = isEnabled() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            DeviceHost.closeOffer()
            WindowsDevices.leaveSettings()
        }
    }
    if (scanning) WindowsPairingScanner(onDismiss = { scanning = false }) { code ->
        scanning = false; error = null
        // 扫到的是网盘同步的同步码：交给下面的「跨网络同步」填好，用户再填自己的网盘账号。
        if (code.startsWith("cyime://relay?")) com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.scannedCode.value = code
        else WindowsDevices.pairQr(code)
    }
    val mergedRows = remember(saved, hostDevices, reachable, pushStates, lastErrors, syncEvents, enabled) {
        mergeLanSyncPeerRows(
            saved = saved,
            hosted = hostDevices,
            reachable = reachable,
            pushStates = pushStates,
            lastErrors = lastErrors,
            syncEvents = syncEvents,
            syncEnabled = enabled,
        )
    }
    WindowsDevicesPanelContent(
        status = status,
        paired = paired,
        devices = devices,
        enabled = enabled,
        confirmation = confirmation,
        error = error,
        saved = saved,
        mergedRows = mergedRows,
        listeningPort = listeningPort,
        lastSyncEvent = lastSyncEvent,
        hostEnabled = hostEnabled,
        hostStatus = hostStatus,
        onScan = { WindowsDevices.cancelPairing(); error = null; scanning = true },
        onRetry = { error = null; WindowsDevices.retryDiscovery() },
        onConnect = { error = null; WindowsDevices.requestNearby(it) },
        onForgetRow = { row ->
            error = null
            if (row.savedPeer != null) {
                WindowsDevices.forget(row.savedPeer)
                row.hostedDevices.filterNot {
                    it.clientId == row.savedPeer.id || it.clientId == row.savedPeer.clientId
                }.forEach { DeviceHost.remove(it) }
            } else {
                row.hostedDevices.forEach { DeviceHost.remove(it) }
            }
        },
        onEnabled = {
            if (it) {
                SettingsPreferences.setClipboardSyncPluginId(context, WindowsDevices.ID)
                DeviceHost.setReceiving(true)
            }
            SettingsPreferences.setClipboardSyncEnabled(context, it)
            enabled = it
        },
        onHostEnabled = { DeviceHost.setEnabled(it) },
        onShowCode = {
            error = null
            DeviceHost.openOffer()
        },
        onConfirm = { requestId ->
            error = null
            runCatching { WindowsDevices.confirmConnection(requestId) }
                .onFailure { error = it.message ?: "连接保存失败，请重试" }
        },
        onCancel = { error = null; WindowsDevices.cancelPairing() },
        localDeviceName = localDeviceName,
        customDeviceName = customDeviceName,
        defaultDeviceName = defaultDeviceName,
        introduceNote = introduceNote,
        onRenameDevice = DeviceHost::setCustomDeviceName,
    )
    if (hostOffer != null) {
        DeviceHostQrDialog(offer = hostOffer!!, name = DeviceHost.deviceName(), onCloseCode = DeviceHost::closeOffer)
    }
}

/**
 * 局域网剪贴板同步面板：合并原本分散的「连接状态 / 我的设备 / 添加设备 / 允许其他设备连接本机」为两张清晰卡片，
 * 按稳定 ID 去重展示真实双向状态、本机接收端口与最近一次同步回执，不改动既有配对与搜索锚点。
 */
@Composable
internal fun WindowsDevicesPanelContent(
    status: String,
    paired: WindowsPeer?,
    devices: List<WindowsPeer>,
    enabled: Boolean,
    confirmation: WindowsPairingConfirmation?,
    error: String?,
    onScan: () -> Unit,
    onRetry: () -> Unit,
    onConnect: (WindowsPeer) -> Unit,
    onForgetRow: (LanSyncPeerRow) -> Unit,
    onEnabled: (Boolean) -> Unit,
    onHostEnabled: (Boolean) -> Unit,
    onShowCode: () -> Unit,
    onConfirm: (Long) -> Unit,
    onCancel: () -> Unit = {},
    saved: List<WindowsPeer> = listOfNotNull(paired),
    mergedRows: List<LanSyncPeerRow> = emptyList(),
    listeningPort: Int? = null,
    lastSyncEvent: PeerSyncEvent? = null,
    hostEnabled: Boolean = false,
    hostStatus: String = "",
    localDeviceName: String = "",
    customDeviceName: String = "",
    defaultDeviceName: String = "",
    introduceNote: String? = null,
    onRenameDevice: (String) -> Unit = {},
) {
    var editingName by remember { mutableStateOf(false) }
    val onlineCount = saved.count { peer -> mergedRows.any { it.savedPeer?.id == peer.id && it.online == true } }
    val summaryDotColor = when {
        !enabled -> MaterialTheme.colorScheme.outline
        onlineCount > 0 -> MaterialTheme.colorScheme.primary
        saved.isEmpty() -> MaterialTheme.colorScheme.outline
        else -> MaterialTheme.colorScheme.error
    }
    val summaryText = when {
        saved.isEmpty() && mergedRows.isEmpty() -> "尚未配对设备"
        !enabled -> "同步已暂停 | 已记住 ${mergedRows.size} 台设备"
        saved.isEmpty() -> "已有 ${mergedRows.size} 台设备连入"
        else -> "在线 $onlineCount/${saved.size} 台"
    }
    val listenText = if (listeningPort != null) "本机接收正常 ($listeningPort)" else "本机接收未启动"

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsSection(title = "局域网同步", content = {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .settingsSearchAnchor("连接状态", bleed = 16.dp, bleedVertical = 6.dp)
                        .settingsSearchAnchor("同步剪贴板", bleed = 16.dp, bleedVertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(summaryDotColor))
                            Text(summaryText, style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            if (enabled || saved.isEmpty()) listenText else "开启后自动向全部已配对设备双向直推文字",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = onEnabled,
                        colors = settingsSwitchColors(),
                        modifier = Modifier.testTag("lan-sync-switch"),
                    )
                }
                if (localDeviceName.isNotBlank()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .settingsSearchAnchor("本机设备名称", bleed = 16.dp, bleedVertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "本机名称：$localDeviceName",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(
                            onClick = { editingName = true },
                            modifier = Modifier.testTag("device-host-rename"),
                        ) {
                            Text("改名")
                        }
                    }
                }
                if (saved.isEmpty() && status.isNotBlank()) {
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                lastSyncEvent?.let { event ->
                    val arrow = if (event.incoming) "收到 <-" else "已发 ->"
                    Text(
                        "最近同步：${formatSyncTime(event.timestampMs)} $arrow ${event.peerName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                introduceNote?.let { note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                confirmation?.let { pending ->
                    HorizontalDivider()
                    Text("${pending.computerName} 连接码", style = MaterialTheme.typography.bodyMedium)
                    Text(pending.code, style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.testTag("windows-pairing-code"))
                    Text("和电脑上显示的连接码一致再确认。", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (pending.ready) Button(onClick = { onConfirm(pending.requestId) },
                            modifier = Modifier.weight(1f).testTag("windows-confirm-pairing")) { Text("我已核对，连接并同步") }
                        TextButton(onClick = onCancel, modifier = Modifier.testTag("windows-cancel-pairing")) { Text("取消") }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (saved.isNotEmpty() || mergedRows.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onRetry) { Text("重新检查") }
                    }
                }
            }
        })

        SettingsSection(title = if (mergedRows.isEmpty()) "添加设备" else "已配对设备 (${mergedRows.size})", content = {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                mergedRows.forEachIndexed { index, row ->
                    val dotColor = when {
                        !enabled -> MaterialTheme.colorScheme.outline
                        row.online == true -> MaterialTheme.colorScheme.primary
                        row.online == false -> MaterialTheme.colorScheme.outlineVariant
                        else -> MaterialTheme.colorScheme.outline
                    }
                    val subtitleParts = buildList {
                        when (row.online) {
                            true -> add("在线")
                            false -> add("离线")
                            null -> if (row.savedPeer != null) add("待检查")
                        }
                        add(row.direction)
                        row.detail?.let { add(it) }
                    }
                    Row(
                        Modifier.fillMaxWidth().testTag("windows-saved:${row.key}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                        Column(Modifier.weight(1f)) {
                            Text(row.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                subtitleParts.joinToString(" | "),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (enabled && row.online == true) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onForgetRow(row) }) {
                            Text(if (row.savedPeer != null) "取消" else "移除")
                        }
                    }
                    if (index < mergedRows.lastIndex) HorizontalDivider()
                }
                if (mergedRows.isNotEmpty()) HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onScan,
                        modifier = Modifier.weight(1f).testTag("windows-scan-connect"),
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("扫码添加", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onShowCode,
                        enabled = hostEnabled,
                        modifier = Modifier.weight(1f).testTag("device-host-show-code"),
                    ) {
                        Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("本机二维码", maxLines = 1)
                    }
                }
                val unpaired = devices.filterNot { peer -> saved.any { it.id == peer.id } }
                if (unpaired.isNotEmpty()) {
                    Text("附近发现", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    unpaired.forEach { peer ->
                        OutlinedButton(onClick = { onConnect(peer) }, modifier = Modifier.fillMaxWidth()) {
                            Text("连接 ${peer.name}")
                        }
                    }
                }
                HorizontalDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .settingsSearchAnchor("让其他手机或平板连接本机", bleed = 16.dp, bleedVertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("允许其他手机/平板连接本机", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (hostEnabled) "开启后可点上方「本机二维码」供其他设备扫码入组；新设备会自动介绍给同网在线设备"
                            else "开启后同一 Wi-Fi 的手机或平板可扫码直接连入本机",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = hostEnabled,
                        onCheckedChange = onHostEnabled,
                        colors = settingsSwitchColors(),
                        modifier = Modifier.testTag("device-host-switch"),
                    )
                }
                if (hostEnabled && hostStatus.contains("无法")) {
                    Text(hostStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (mergedRows.isEmpty()) {
                    TextButton(onClick = onRetry) { Text("重新查找附近设备") }
                }
            }
        })
    }
    if (editingName) {
        var draft by remember(customDeviceName) { mutableStateOf(customDeviceName) }
        AlertDialog(
            onDismissRequest = { editingName = false },
            title = { Text("本机设备名称") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { if (it.length <= 64) draft = it },
                        singleLine = true,
                        label = { Text("显示名称") },
                        placeholder = { Text(defaultDeviceName) },
                        supportingText = { Text("留空则使用系统设备名，已连接设备会在下次检查时更新") },
                        modifier = Modifier.fillMaxWidth().testTag("device-host-name-input"),
                    )
                    if (draft.isNotEmpty()) {
                        TextButton(onClick = { draft = "" }) { Text("恢复默认") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameDevice(draft)
                    editingName = false
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingName = false }) { Text("取消") }
            },
        )
    }
}
