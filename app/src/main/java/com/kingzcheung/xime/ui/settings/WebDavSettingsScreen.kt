package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.MenuBook
import androidx.compose.material.icons.twotone.Palette
import androidx.compose.material.icons.twotone.Person
import androidx.compose.material.icons.twotone.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.BackupManager
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.webdav.WebDav
import com.kingzcheung.xime.webdav.WebDavAutoBackup
import com.kingzcheung.xime.webdav.WebDavBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 内置 WebDAV（11-25 他：「那你赶紧做呀 你都写上了」）：填一次网盘账号，剪贴板跨网络同步和云端备份都用它。默认什么都不开。
 * 剪贴板同步的开关在「剪贴板同步 › 跨网络同步」，这里只填账号（11-27：只留加密的那一条，账号只填一处）。
 * 账号密码只存本机，不进备份包。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WebDavSettingsContent(
    onBack: () -> Unit,
    onThemeChanged: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { WebDav.config(context) }
    var url by remember { mutableStateOf(saved.url) }
    var user by remember { mutableStateOf(saved.user) }
    var password by remember { mutableStateOf(saved.password) }
    var folder by remember { mutableStateOf(saved.folder.ifBlank { WebDav.DEFAULT_FOLDER }) }
    var configured by remember { mutableStateOf(saved.configured) }
    var includeAppearanceMedia by remember { mutableStateOf(BackupChoices.includeAppearanceMedia(context)) }
    var includeCellDictionaries by remember { mutableStateOf(BackupChoices.includeCellDictionaries(context)) }
    var includePersonal by remember { mutableStateOf(BackupChoices.includePersonal(context)) }
    var includeClipboardHistory by remember { mutableStateOf(BackupChoices.includeClipboardHistory(context)) }
    var autoBackupConfig by remember { mutableStateOf(WebDavAutoBackup.loadConfig(context)) }
    var autoBackupLastRun by remember { mutableStateOf(WebDavAutoBackup.loadLastRun(context)) }
    var localSizes by remember { mutableStateOf<BackupManager.BackupSizeSummary?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            BackupManager.cleanupStalePendingBackups(context.cacheDir)
            localSizes = BackupManager.estimateLocalSizes(context.filesDir)
        }
    }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var backups by remember { mutableStateOf<List<WebDavBackup.Entry>?>(null) }
    val pendingImportState = remember { mutableStateOf<Triple<String, java.io.File, BackupManager.BackupArchivePreview>?>(null) }
    var pendingImport by pendingImportState
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { BackupManager.discardStagedBackup(pendingImportState.value?.second) }
    }
    var pendingDelete by remember { mutableStateOf<String?>(null) }

    fun run(op: String, block: suspend () -> String) {
        busy = op
        message = null
        scope.launch {
            message = try { block() } catch (error: Exception) { error.message ?: error.javaClass.simpleName }
            busy = null
        }
    }

    fun refreshList() = run("list") {
        val list = withContext(Dispatchers.IO) { WebDavBackup.list(context) }
        backups = list
        if (list.isEmpty()) "云端还没有备份" else "云端有 ${list.size} 份备份"
    }

    pendingImport?.let { (name, archiveFile, preview) ->
        BackupRestoreSelectDialog(
            archiveFile = archiveFile,
            preview = preview,
            title = "从「$name」恢复",
            onDismiss = {
                BackupManager.discardStagedBackup(archiveFile)
                pendingImport = null
            },
            onConfirm = { restoreOptions ->
                pendingImport = null
                run("restore") {
                    withContext(Dispatchers.IO) {
                        try {
                            BackupManager.importBackup(context, archiveFile, restoreOptions)
                        } finally {
                            BackupManager.discardStagedBackup(archiveFile)
                        }
                    }.fold(
                        onSuccess = { report ->
                            onThemeChanged()
                            formatBackupRestoreResult(report)
                        },
                        onFailure = { "恢复失败：${it.message ?: "未知错误"}" },
                    )
                }
            },
        )
    }
    pendingDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除云端备份") },
            text = { Text("从网盘上删掉「$name」，删了找不回来。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    run("delete") {
                        withContext(Dispatchers.IO) { WebDavBackup.delete(context, name) }
                        backups = backups?.filterNot { it.name == name }
                        "已删除"
                    }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("WebDAV 同步与备份", modifier = Modifier.settingsSearchTitleAnchor("WebDAV 同步与备份")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).imePadding().settingsVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSection(title = "服务器", content = {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("支持任何标准 WebDAV 服务器（坚果云、Nextcloud、群晖、Alist 等）；公网须用 https://，局域网可用 http://。以坚果云为例：地址填 ${WebDav.JIANGUOYUN_URL}，账号是登录邮箱，密码在网页「账户信息 › 安全选项 › 第三方应用管理」里生成。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth().testTag("webdav-url"),
                        label = { Text("服务器地址") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth().testTag("webdav-user"),
                        label = { Text("账号") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth().testTag("webdav-password"),
                        label = { Text("密码 / 应用密码") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    OutlinedTextField(folder, { folder = it }, Modifier.fillMaxWidth().testTag("webdav-folder"),
                        label = { Text("网盘里的文件夹") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(enabled = busy == null, modifier = Modifier.testTag("webdav-save"), onClick = {
                            val config = WebDav.Config(url.trim(), user.trim(), password, folder.trim().ifBlank { WebDav.DEFAULT_FOLDER })
                            WebDav.save(context, config)
                            configured = config.configured
                            WebDavAutoBackup.syncSchedule(context)
                            com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.accountChanged(context)
                            run("test") {
                                val problem = withContext(Dispatchers.IO) {
                                    com.kingzcheung.xime.webdav.WebDavClient(config).test()
                                }
                                problem?.let { "连不上：$it" } ?: "已保存，连接正常"
                            }
                        }) { Text("保存并测试") }
                    }
                    if (busy == "test") Text("正在连接…", style = MaterialTheme.typography.bodySmall)
                }
            })

            val relayEnabled by com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.enabled.collectAsState()
            val relayStatus by com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.status.collectAsState()
            val settingsJump = LocalSettingsJump.current
            remember { com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.initialize(context) }
            SettingsSection(title = "剪贴板云同步", content = {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (relayEnabled) "当前状态：$relayStatus（仅同步最新复制的 1 条文本，不含常用语、历史列表的删除、固定与排序位置）"
                        else "已填好上方网盘账号后，可开启剪贴板跨网络同步（无需连接电脑也能云同步；仅同步最新复制的 1 条文本，不含常用语、历史列表的删除、固定与排序位置）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = {
                            settingsJumpEntry("通过网盘同步")?.let { entry -> settingsJump?.invoke(entry) }
                        },
                        enabled = settingsJump != null,
                        modifier = Modifier.fillMaxWidth().testTag("webdav-open-clipboard-relay"),
                    ) {
                        Text(if (relayEnabled) "管理剪贴板云同步" else "去开启剪贴板云同步")
                    }
                }
            })

            SettingsSection(title = "云端备份", content = {
                val mediaSizeText = localSizes?.let { "（约 ${formatBackupBytes(it.appearanceMediaBytes)}）" }.orEmpty()
                val cellSizeText = localSizes?.let { "（约 ${formatBackupBytes(it.cellDictionariesBytes)}）" }.orEmpty()
                val personalSizeText = localSizes?.let { "（约 ${formatBackupBytes(it.personalBytes)}）" }.orEmpty()
                SettingsToggleItem(
                    icon = Icons.TwoTone.Palette,
                    title = "包含皮肤、字体与按键音效",
                    subtitle = "自定义皮肤贴图、已存槽位、字体文件与音效包$mediaSizeText，关闭可显著减小备份体积",
                    checked = includeAppearanceMedia,
                    onCheckedChange = { includeAppearanceMedia = it; BackupChoices.setIncludeAppearanceMedia(context, it) },
                )
                SettingsToggleItem(
                    icon = Icons.TwoTone.MenuBook,
                    title = "包含分类词库",
                    subtitle = "已下载或导入的分类词库$cellSizeText",
                    checked = includeCellDictionaries,
                    onCheckedChange = { includeCellDictionaries = it; BackupChoices.setIncludeCellDictionaries(context, it) },
                )
                SettingsToggleItem(
                    icon = Icons.TwoTone.Person,
                    title = "包含个人词库与学习数据",
                    subtitle = "自造词、英文词库/固定词与词频$personalSizeText（恢复时会覆盖本机已有学习记录；云端备份自动剥离在线语音 API 密钥）",
                    checked = includePersonal,
                    onCheckedChange = { includePersonal = it; BackupChoices.setIncludePersonal(context, it) },
                )
                SettingsToggleItem(
                    icon = Icons.TwoTone.ContentPaste,
                    title = "包含剪贴板历史",
                    subtitle = "没固定的剪贴板记录也备份",
                    checked = includeClipboardHistory,
                    onCheckedChange = { includeClipboardHistory = it; BackupChoices.setIncludeClipboardHistory(context, it) },
                )
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("与「整机备份与恢复」共用上方开关，放在网盘「${folder.ifBlank { WebDav.DEFAULT_FOLDER }}/backups」里；不含账号密码与在线语音 API 密钥，恢复时可再次按需勾选。云端备份为整包快照，不会自动双向合并两台设备的修改或删除。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(enabled = configured && busy == null, modifier = Modifier.weight(1f).testTag("webdav-upload"), onClick = {
                            run("upload") {
                                val name = withContext(Dispatchers.IO) {
                                    WebDavBackup.upload(
                                        context = context,
                                        includePersonal = includePersonal,
                                        includeClipboardHistory = includeClipboardHistory,
                                        includeAppearanceMedia = includeAppearanceMedia,
                                        includeCellDictionaries = includeCellDictionaries,
                                    )
                                }
                                backups = null
                                val extras = buildList {
                                    if (includeAppearanceMedia) add("皮肤字体音效")
                                    if (includeCellDictionaries) add("分类词库")
                                    if (includePersonal) add("个人词库与学习数据")
                                }
                                val detail = if (extras.isNotEmpty()) "（含${extras.joinToString("、")}）" else "（精简设置包）"
                                "已上传「$name」$detail"
                            }
                        }) { Text("上传备份") }
                        OutlinedButton(enabled = configured && busy == null, modifier = Modifier.weight(1f).testTag("webdav-list"),
                            onClick = { refreshList() }) { Text("从云端恢复") }
                    }
                    backups?.forEach { entry ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.name, style = MaterialTheme.typography.bodyMedium)
                                Text(listOfNotNull(
                                    entry.modifiedAt.takeIf { it > 0 }?.let {
                                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(it))
                                    },
                                    entry.size.takeIf { it >= 0 }?.let { android.text.format.Formatter.formatShortFileSize(context, it) },
                                ).joinToString(" / "), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(enabled = busy == null, onClick = {
                                run("download") {
                                    val staged = withContext(Dispatchers.IO) {
                                        val file = WebDavBackup.downloadToFile(context, entry.name)
                                        try {
                                            file to BackupManager.inspectArchive(file)
                                        } catch (t: Throwable) {
                                            BackupManager.discardStagedBackup(file)
                                            throw t
                                        }
                                    }
                                    BackupManager.discardStagedBackup(pendingImport?.second)
                                    pendingImport = Triple(entry.name, staged.first, staged.second)
                                    "已下载「${entry.name}」，请选择要恢复的内容"
                                }
                            }) { Text("恢复") }
                            TextButton(enabled = busy == null, onClick = { pendingDelete = entry.name }) { Text("删除") }
                        }
                    }
                    if (busy != null && busy != "test") Text("正在处理…", style = MaterialTheme.typography.bodySmall)
                    message?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("webdav-message"))
                    }
                }
            })

            SettingsSection(title = "定时自动备份", searchKey = "定时自动备份", content = {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (configured) {
                            "按设定周期在后台自动打包上传（沿用上方 4 项备份内容开关），文件以「CJ输入法自动备份-」命名，自动清理旧副本时不会影响手动备份。"
                        } else {
                            "请先在上方保存可用的 WebDAV 服务器账号后再开启定时自动备份。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WebDavAutoBackup.Interval.entries.forEach { option ->
                            SettingsChoiceChip(
                                selected = autoBackupConfig.interval == option,
                                enabled = configured || option == WebDavAutoBackup.Interval.OFF,
                                onClick = {
                                    val next = autoBackupConfig.copy(interval = option)
                                    autoBackupConfig = next
                                    WebDavAutoBackup.saveConfig(context, next)
                                },
                                label = option.label,
                                modifier = Modifier.testTag("webdav-auto-interval:${option.id}"),
                            )
                        }
                    }
                }
                if (autoBackupConfig.interval != WebDavAutoBackup.Interval.OFF) {
                    SettingsToggleItem(
                        icon = Icons.TwoTone.Wifi,
                        title = "仅在 Wi-Fi 下自动备份",
                        subtitle = "关闭后允许在移动网络下自动上传备份",
                        checked = autoBackupConfig.wifiOnly,
                        onCheckedChange = { wifiOnly ->
                            val next = autoBackupConfig.copy(wifiOnly = wifiOnly)
                            autoBackupConfig = next
                            WebDavAutoBackup.saveConfig(context, next)
                        },
                    )
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("云端自动保留份数", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "超出份数时自动删除最早的定时备份，手动上传的备份不受影响",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            WebDavAutoBackup.KEEP_COUNT_CHOICES.forEach { count ->
                                SettingsChoiceChip(
                                    selected = autoBackupConfig.keepCount == count,
                                    onClick = {
                                        val next = autoBackupConfig.copy(keepCount = count)
                                        autoBackupConfig = next
                                        WebDavAutoBackup.saveConfig(context, next)
                                    },
                                    label = if (count == 0) "不自动清理" else "保留 $count 份",
                                    modifier = Modifier.testTag("webdav-auto-keep:$count"),
                                )
                            }
                        }
                        val statusLine = if (autoBackupLastRun.timestampMs > 0L) {
                            val timeText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                                .format(Date(autoBackupLastRun.timestampMs))
                            if (autoBackupLastRun.success) "上次自动备份：$timeText（${autoBackupLastRun.detail}）"
                            else "上次自动备份失败（$timeText）：${autoBackupLastRun.detail}"
                        } else {
                            "尚未执行过自动备份，系统将在满足条件时按周期自动上传"
                        }
                        Text(
                            text = statusLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (autoBackupLastRun.timestampMs > 0L && !autoBackupLastRun.success) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.testTag("webdav-auto-status"),
                        )
                    }
                }
            })
        }
    }
}
