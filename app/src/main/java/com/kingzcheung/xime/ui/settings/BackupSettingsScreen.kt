package com.kingzcheung.xime.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.Download
import androidx.compose.material.icons.twotone.Person
import androidx.compose.material.icons.twotone.Sync
import androidx.compose.material.icons.twotone.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.BackupManager
import com.kingzcheung.xime.settings.SkinExportOptions
import com.kingzcheung.xime.settings.SkinImportPreview
import com.kingzcheung.xime.settings.StudioSkinPackageManager
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 备份与恢复：把设置导出为本地 zip，或从 zip 恢复。
 *
 * 文件位置完全由系统文件选择器决定，备份包不上传、不发送到其他地方。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupSettingsContent(
    onBack: () -> Unit,
    onThemeChanged: () -> Unit = {},
    onOpenWebDav: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val customStyle = rememberKeyCustomStyleConfig()
    var pkgPrefRev by remember { mutableIntStateOf(0) }
    var showExportPkgDialog by remember { mutableStateOf(false) }
    var pendingExportPkgOptions by remember { mutableStateOf<SkinExportOptions?>(null) }
    var importPkgPreview by remember { mutableStateOf<SkinImportPreview?>(null) }
    var pkgBusy by remember { mutableStateOf(false) }
    var pkgMessage by remember { mutableStateOf<String?>(null) }

    val savePkgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val opts = pendingExportPkgOptions
        pendingExportPkgOptions = null
        if (uri != null && opts != null) {
            pkgBusy = true
            pkgMessage = null
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    StudioSkinPackageManager.exportToUri(context, uri, customStyle, opts)
                }
                pkgBusy = false
                res.onSuccess { stats ->
                    val parts = buildList {
                        if (stats.imageCount > 0) add("${stats.imageCount} 张贴图")
                        if (stats.fontCount > 0) add("${stats.fontCount} 个字体")
                        if (stats.layoutCount > 0) add("${stats.layoutCount} 个自定义布局")
                    }
                    val detail = if (parts.isEmpty()) "" else "（含 ${parts.joinToString("，")}）"
                    pkgMessage = "配置包已导出$detail"
                    Toast.makeText(context, pkgMessage, Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    pkgMessage = "导出失败：${err.message ?: "未知错误"}"
                    Toast.makeText(context, pkgMessage, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val pickImportPkgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pkgBusy = true
            pkgMessage = null
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    StudioSkinPackageManager.inspectUri(context, uri)
                }
                pkgBusy = false
                res.onSuccess { preview ->
                    StudioSkinPackageManager.discardPreview(importPkgPreview)
                    importPkgPreview = preview
                }.onFailure { err ->
                    pkgMessage = "无法读取配置包：${err.message ?: "格式错误"}"
                    Toast.makeText(context, pkgMessage, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    // 和其他开关一样记住选择（以前只存在页面状态里，退出再进来就变回关）。
    var includePersonal by remember { mutableStateOf(BackupChoices.includePersonal(context)) }
    var includeClipboardHistory by remember { mutableStateOf(BackupChoices.includeClipboardHistory(context)) }
    // 当前操作（"export"/"import"）：loading 只出现在触发它的按钮上，其余按钮仅禁用
    var busyOp by remember { mutableStateOf<String?>(null) }
    val busy = busyOp != null
    var message by remember { mutableStateOf<String?>(null) }
    val pendingImportState = remember { mutableStateOf<java.io.File?>(null) }
    var pendingImport by pendingImportState
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { BackupManager.discardStagedBackup(pendingImportState.value) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busyOp = "export"
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { BackupManager.exportTo(context, uri, includePersonal, includeClipboardHistory) }
            busyOp = null
            message = result.fold(
                onSuccess = { report ->
                    val base = "备份已导出" + if (includePersonal) "(含个人词库与学习数据)" else ""
                    if (report.clipboardWarning != null) "$base；${report.clipboardWarning}" else base
                },
                onFailure = { "导出失败：${it.message ?: "未知错误"}" }
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busyOp = "import"
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { BackupManager.stageBackup(context, uri) }
            busyOp = null
            result.fold(
                onSuccess = { file ->
                    BackupManager.discardStagedBackup(pendingImport)
                    pendingImport = file
                },
                onFailure = { message = "无法导入：${it.message ?: "未知错误"}" }
            )
        }
    }

    pendingImport?.let { archiveFile ->
        AlertDialog(
            onDismissRequest = {
                BackupManager.discardStagedBackup(archiveFile)
                pendingImport = null
            },
            title = { Text("从备份恢复") },
            text = { Text("备份里的设置和词库会覆盖现在的，剪贴板记录会合并。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    busyOp = "import"
                    message = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { BackupManager.importBackup(context, archiveFile) }
                        busyOp = null
                        message = result.fold(
                            onSuccess = { report ->
                                when (val clip = report.clipboardStatus) {
                                    BackupManager.ClipboardRestoreStatus.Absent -> "恢复完成，设置已生效"
                                    BackupManager.ClipboardRestoreStatus.TooLarge ->
                                        "设置已恢复，但备份中的剪贴板数据过大未导入，请保留原备份"
                                    is BackupManager.ClipboardRestoreStatus.Failed ->
                                        "设置已恢复，但剪贴板恢复失败，请保留原备份"
                                    is BackupManager.ClipboardRestoreStatus.Imported -> {
                                        if (clip.notSaved == 0 && clip.trimmed == 0) {
                                            if (clip.added > 0 || clip.existing > 0) {
                                                "恢复完成，设置已生效（剪贴板新增 ${clip.added} 条，已有 ${clip.existing} 条）"
                                            } else {
                                                "恢复完成，设置已生效"
                                            }
                                        } else {
                                            val extra = buildList {
                                                if (clip.notSaved > 0) add("未保存 ${clip.notSaved} 条")
                                                if (clip.trimmed > 0) add("超上限清理 ${clip.trimmed} 条")
                                            }.joinToString("，")
                                            "设置已恢复，但剪贴板部分记录未保存（新增 ${clip.added} 条，已有 ${clip.existing} 条，$extra），请保留原备份"
                                        }
                                    }
                                }
                            },
                            onFailure = { "恢复失败：${it.message ?: "未知错误"}" }
                        )
                    }
                }) { Text("覆盖并恢复") }
            },
            dismissButton = {
                TextButton(onClick = {
                    BackupManager.discardStagedBackup(archiveFile)
                    pendingImport = null
                }) { Text("取消") }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("备份与配置包", modifier = Modifier.settingsSearchTitleAnchor("备份与恢复")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .settingsVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsSection(
                title = "皮肤与布局配置包（分享与局部导入）",
                content = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "按需勾选配色、贴图、主题留白、单键尺寸、字体或指定的自定义布局打包分享；导入时可局部套用，自定义布局自动避重名追加，不影响个人词库与剪贴板。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Button(
                                onClick = { showExportPkgDialog = true },
                                modifier = Modifier.weight(1f),
                                enabled = !pkgBusy && !busy,
                            ) {
                                BusyIcon(pkgBusy) {
                                    Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Text("导出 / 分享", modifier = Modifier.padding(start = 6.dp))
                            }
                            OutlinedButton(
                                onClick = { pickImportPkgLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f),
                                enabled = !pkgBusy && !busy,
                            ) {
                                Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("导入配置包", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        pkgMessage?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )

            SettingsSection(
                title = "整机备份与恢复（换机与完整迁移）",
                content = {
                    SettingsToggleItem(
                        icon = Icons.TwoTone.Person,
                        title = "包含个人词库与学习数据",
                        subtitle = "自造词、词频、个人词库及在线语音配置（含接口密钥，请注意妥善保管备份）",
                        checked = includePersonal,
                        onCheckedChange = { includePersonal = it; BackupChoices.setIncludePersonal(context, it) }
                    )
                    SettingsToggleItem(
                        icon = Icons.TwoTone.ContentPaste,
                        title = "包含剪贴板历史",
                        subtitle = "没固定的剪贴板记录也备份",
                        checked = includeClipboardHistory,
                        onCheckedChange = { includeClipboardHistory = it; BackupChoices.setIncludeClipboardHistory(context, it) }
                    )
                    Text(
                        text = "总会备份设置、主题、布局、常用语、打字统计和固定的剪贴板记录；不含插件、离线模型、最近剪贴板图片与剪贴板密码。仅在勾选上方隐私数据时才带出在线语音密钥。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    )
                }
            )

            SettingsSection(
                title = "操作",
                content = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = {
                                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                                    exportLauncher.launch("CJIME备份-$date.zip")
                                },
                                modifier = Modifier.weight(1f),
                                enabled = !busy
                            ) {
                                BusyIcon(busyOp == "export") {
                                    Icon(Icons.TwoTone.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Text("导出备份", modifier = Modifier.padding(start = 6.dp))
                            }
                            OutlinedButton(
                                // 不按类型过滤：别处传来的 zip 可能被标成 application/x-zip-compressed 等别的类型，
                                // 在选择器里会变灰选不了；是不是 CyIME 备份由 readBackup 看内容判断。
                                onClick = { importLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f),
                                enabled = !busy
                            ) {
                                BusyIcon(busyOp == "import") {
                                    Icon(Icons.TwoTone.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Text("从备份恢复", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        Text(
                            text = "备份只存到你选的位置；要传到网盘，用下面的 WebDAV。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        message?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )

            SettingsSection(
                title = "云端",
                content = {
                    val configured = remember { com.kingzcheung.xime.webdav.WebDav.isConfigured(context) }
                    SettingsItem(
                        icon = Icons.TwoTone.Sync,
                        title = "WebDAV 云端备份",
                        subtitle = "填一次服务器，备份传到网盘，跨网络剪贴板同步也能用",
                        onClick = onOpenWebDav,
                        showArrow = true,
                        status = if (configured) "已设置" else "未设置",
                    )
                }
            )
        }
    }

    if (showExportPkgDialog) {
        ZonePackageExportDialog(
            context = context,
            customStyle = customStyle,
            prefRev = pkgPrefRev,
            busy = pkgBusy,
            onDismiss = { showExportPkgDialog = false },
            onShare = { opts ->
                showExportPkgDialog = false
                pkgBusy = true
                pkgMessage = null
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        StudioSkinPackageManager.exportForShare(context, customStyle, opts)
                    }
                    pkgBusy = false
                    res.onSuccess { (shareUri, _) ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(Intent.createChooser(intent, "分享 CJIME 配置包")) }
                    }.onFailure { err ->
                        pkgMessage = "打包失败：${err.message ?: "未知错误"}"
                        Toast.makeText(context, pkgMessage, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onSaveFile = { opts ->
                showExportPkgDialog = false
                pendingExportPkgOptions = opts
                savePkgLauncher.launch(StudioSkinPackageManager.suggestedFileName(opts.skinName))
            },
        )
    }

    val activePkgPreview = importPkgPreview
    if (activePkgPreview != null) {
        ZonePackageImportDialog(
            preview = activePkgPreview,
            busy = pkgBusy,
            onDismiss = {
                StudioSkinPackageManager.discardPreview(activePkgPreview)
                importPkgPreview = null
            },
            onConfirm = { opts ->
                pkgBusy = true
                pkgMessage = null
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        StudioSkinPackageManager.applyImportedPackageDetailed(context, activePkgPreview, opts)
                    }
                    pkgBusy = false
                    importPkgPreview = null
                    res.onSuccess { applied ->
                        pkgPrefRev++
                        onThemeChanged()
                        val layoutHint = if (applied.importedLayoutNames.isNotEmpty()) {
                            "，已导入布局：${applied.importedLayoutNames.joinToString("、")}"
                        } else ""
                        pkgMessage = "已导入「${activePkgPreview.skinName}」$layoutHint"
                        Toast.makeText(context, pkgMessage, Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        pkgMessage = "导入失败：${err.message ?: "未知错误"}"
                        Toast.makeText(context, pkgMessage, Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }
}

@Composable
private fun BusyIcon(busy: Boolean, icon: @Composable () -> Unit) {
    if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) else icon()
}

/** 备份页记住的选项。 */
internal object BackupChoices {
    const val KEY_INCLUDE_PERSONAL = "backup_include_personal"
    fun includePersonal(context: android.content.Context): Boolean =
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_INCLUDE_PERSONAL, false)
    fun setIncludePersonal(context: android.content.Context, include: Boolean) {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_INCLUDE_PERSONAL, include).apply()
    }

    /** 「包含剪贴板历史」，默认关（用户 11-11 转述）；固定和分组的记录不看它，总会备份。 */
    const val KEY_INCLUDE_CLIPBOARD_HISTORY = "backup_include_clipboard_history"
    fun includeClipboardHistory(context: android.content.Context): Boolean =
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_INCLUDE_CLIPBOARD_HISTORY, false)
    fun setIncludeClipboardHistory(context: android.content.Context, include: Boolean) {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_INCLUDE_CLIPBOARD_HISTORY, include).apply()
    }
}
