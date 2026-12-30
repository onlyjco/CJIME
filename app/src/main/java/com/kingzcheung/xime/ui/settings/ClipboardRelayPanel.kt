package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel
import com.kingzcheung.xime.clipboard.sync.FavoritesSyncChannel
import com.kingzcheung.xime.clipboard.sync.RelayFailure
import com.kingzcheung.xime.clipboard.sync.WindowsDevices
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.webdav.WebDav
import kotlinx.coroutines.launch

/**
 * 跨网络同步（用户 11-26 选定只经自己的网盘 WebDAV）：不在同一个 Wi-Fi 时，电脑、手机、平板经网盘里的
 * 加密文件同步复制的文字。和上面的「同步剪贴板」一起工作：开这里会一并打开同步剪贴板。
 * 网盘账号只在「WebDAV 同步与备份」填一处（11-27），这里只选新建还是加入（同步码）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClipboardRelayPanel(onOpenWebDav: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    remember { ClipboardRelayChannel.initialize(context) }
    val enabled by ClipboardRelayChannel.enabled.collectAsState()
    val configured by ClipboardRelayChannel.configured.collectAsState()
    val status by ClipboardRelayChannel.status.collectAsState()
    val failed by ClipboardRelayChannel.failed.collectAsState()
    val favoritesStatus by FavoritesSyncChannel.status.collectAsState()
    val favoritesFailed by FavoritesSyncChannel.failed.collectAsState()
    val scanned by ClipboardRelayChannel.scannedCode.collectAsState()
    var syncingFavorites by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    // 从「WebDAV 同步与备份」回来或偏好写入后实时刷新账号，避免停留在返回前的旧状态。
    var account by remember { mutableStateOf(WebDav.config(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(context, lifecycleOwner) {
        val webdavPrefs = context.applicationContext.getSharedPreferences(WebDav.PREFS, Context.MODE_PRIVATE)
        val refresh = { account = WebDav.config(context) }
        val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        webdavPrefs.registerOnSharedPreferenceChangeListener(prefListener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        refresh()
        onDispose {
            webdavPrefs.unregisterOnSharedPreferenceChangeListener(prefListener)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }
    val accountReady = account.configured && account.user.isNotBlank() && account.password.isNotEmpty()
    var code by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showCode by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(scanned) {
        scanned?.let { code = it; editing = true; error = null; ClipboardRelayChannel.scannedCode.value = null }
    }
    fun turnOnClipboardSync() {
        SettingsPreferences.setClipboardSyncPluginId(context, WindowsDevices.ID)
        SettingsPreferences.setClipboardSyncEnabled(context, true)
    }
    SettingsSection(title = "跨网络同步", content = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.settingsSearchAnchor("通过网盘同步", bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("通过网盘同步")
                    Text("不在同一个 Wi-Fi 时，经你自己的网盘（WebDAV）端到端加密同步最新剪贴板与文字常用语（不含图片常用语与剪贴板历史）。",
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = enabled || editing, modifier = Modifier.testTag("relay-switch"), onCheckedChange = { on ->
                    error = null
                    when {
                        !on -> { editing = false; ClipboardRelayChannel.setEnabled(context, false) }
                        configured -> { ClipboardRelayChannel.setEnabled(context, true); turnOnClipboardSync() }
                        else -> editing = true
                    }
                })
            }
            if (editing && !accountReady) {
                SettingsJumpText(
                    "先在「WebDAV 同步与备份」填好网盘地址、账号和应用密码，这里不用再填。",
                    jumps = listOf("WebDAV 同步与备份"),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = onOpenWebDav, modifier = Modifier.weight(1f).testTag("relay-open-webdav")) { Text("去填网盘账号") }
                    TextButton(onClick = { editing = false; error = null; code = "" }) { Text("取消") }
                }
            } else if (editing) {
                Text("网盘：${account.user} (${android.net.Uri.parse(account.url).host ?: account.url})",
                    style = MaterialTheme.typography.bodyMedium)
                if (code.isNotEmpty()) Text("已填好同步码，保存就能加入。", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("同步码（可选）") }, singleLine = true,
                    supportingText = { Text("加入别的设备的同步：在那台设备点「显示同步码」，用上面的「扫码添加」扫，或粘贴到这里。不填就新建。") },
                    modifier = Modifier.fillMaxWidth().testTag("relay-code"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = !saving, modifier = Modifier.weight(1f).testTag("relay-save"), onClick = {
                        saving = true; error = null
                        scope.launch {
                            try {
                                ClipboardRelayChannel.configure(context, code)
                                turnOnClipboardSync()
                                editing = false; code = ""
                            } catch (e: IllegalArgumentException) { error = e.message }
                            catch (e: RelayFailure) { error = e.message }
                            finally { saving = false }
                        }
                    }) { Text(if (saving) "正在连接网盘…" else "保存并连接") }
                    TextButton(enabled = !saving, onClick = { editing = false; error = null; code = "" }) { Text("取消") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } else if (enabled) {
                Text(status, style = MaterialTheme.typography.bodyMedium,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                Text("常用语：$favoritesStatus", style = MaterialTheme.typography.bodySmall,
                    color = if (favoritesFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("relay-favorites-status"))
                Text("剪贴板打开键盘时取一次、键盘开着每 30 秒取一次；文字常用语改动后自动上传，打开键盘每 5 分钟按 ETag 增量拉取。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = !syncingFavorites,
                        onClick = {
                            syncingFavorites = true
                            scope.launch {
                                try {
                                    FavoritesSyncChannel.syncNow(context)
                                } catch (_: Exception) {
                                    // 具体失败原因已写入 favoritesStatus
                                } finally {
                                    syncingFavorites = false
                                }
                            }
                        },
                        modifier = Modifier.testTag("relay-sync-favorites"),
                    ) { Text(if (syncingFavorites) "同步中…" else "同步常用语") }
                    TextButton(onClick = { showCode = ClipboardRelayChannel.code() }, modifier = Modifier.testTag("relay-show-code")) { Text("显示同步码") }
                    TextButton(onClick = onOpenWebDav) { Text("修改网盘账号") }
                }
            }
        }
    })
    showCode?.let { text ->
        val bitmap = remember(text) { qrBitmap(text) }
        AlertDialog(onDismissRequest = { showCode = null }, confirmButton = { TextButton(onClick = { showCode = null }) { Text("关闭") } },
            title = { Text("同步码") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(bitmap, "同步码", Modifier.size(240.dp).background(Color.White).testTag("relay-qr"), filterQuality = FilterQuality.None)
                    Text("在另一台设备上扫码或粘贴这串字加入。同步码就是钥匙，不要发给别人。", style = MaterialTheme.typography.bodyMedium)
                    SelectionContainer { androidx.compose.material3.Text(text, style = MaterialTheme.typography.bodySmall) }
                }
            })
    }
}
