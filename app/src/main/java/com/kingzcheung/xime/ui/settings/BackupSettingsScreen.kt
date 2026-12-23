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
import androidx.compose.material.icons.twotone.MenuBook
import androidx.compose.material.icons.twotone.Palette
import androidx.compose.material.icons.twotone.Person
import androidx.compose.material.icons.twotone.Sync
import androidx.compose.material.icons.twotone.Upload
import androidx.compose.ui.Alignment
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
    var busyOp by remember { mutableStateOf<String?>(null) }
    val busy = busyOp != null
    var message by remember { mutableStateOf<String?>(null) }
    val pendingImportState = remember { mutableStateOf<Pair<java.io.File, BackupManager.BackupArchivePreview>?>(null) }
    var pendingImport by pendingImportState
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { BackupManager.discardStagedBackup(pendingImportState.value?.first) }
    }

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
                if (res.isSuccess) {
                    pkgBusy = false
                    val preview = res.getOrThrow()
                    StudioSkinPackageManager.discardPreview(importPkgPreview)
                    importPkgPreview = preview
                    return@launch
                }
                // 用户若在配置包入口误选了完整备份 ZIP，自动分流到完整备份恢复弹窗。
                val backupRes = withContext(Dispatchers.IO) {
                    BackupManager.stageBackup(context, uri).mapCatching { file ->
                        try {
                            file to BackupManager.inspectArchive(file)
                        } catch (e: Throwable) {
                            BackupManager.discardStagedBackup(file)
                            throw e
                        }
                    }
                }
                pkgBusy = false
                if (backupRes.isSuccess) {
                    val staged = backupRes.getOrThrow()
                    BackupManager.discardStagedBackup(pendingImport?.first)
                    pendingImport = staged
                    message = "已识别为「完整备份包」，请选择要恢复的项"
                } else {
                    val err = res.exceptionOrNull()
                    pkgMessage = "无法读取配置包：${err?.message ?: "格式错误"}"
                    Toast.makeText(context, pkgMessage, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    // 和其他开关一样记住选择（以前只存在页面状态里，退出再进来就变回关）。
    var includeAppearanceMedia by remember { mutableStateOf(BackupChoices.includeAppearanceMedia(context)) }
    var includeCellDictionaries by remember { mutableStateOf(BackupChoices.includeCellDictionaries(context)) }
    var includePersonal by remember { mutableStateOf(BackupChoices.includePersonal(context)) }
    var includeClipboardHistory by remember { mutableStateOf(BackupChoices.includeClipboardHistory(context)) }
    var localSizes by remember { mutableStateOf<BackupManager.BackupSizeSummary?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            BackupManager.cleanupStalePendingBackups(context.cacheDir)
            localSizes = BackupManager.estimateLocalSizes(context.filesDir)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busyOp = "export"
        message = null
        val options = BackupManager.BackupOptions(
            includeSettings = true,
            includeAppearanceMedia = includeAppearanceMedia,
            includeCellDictionaries = includeCellDictionaries,
            includePersonal = includePersonal,
            includeClipboard = true,
            includeClipboardHistory = includeClipboardHistory,
        )
        scope.launch {
            val result = withContext(Dispatchers.IO) { BackupManager.exportTo(context, uri, options) }
            busyOp = null
            message = result.fold(
                onSuccess = { report ->
                    val extras = buildList {
                        if (includeAppearanceMedia) add("皮肤字体音效")
                        if (includeCellDictionaries) add("分类词库")
                        if (includePersonal) add("个人词库与学习数据")
                    }
                    val base = "备份已导出" + if (extras.isNotEmpty()) "（含${extras.joinToString("、")}）" else "（精简设置包）"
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
            val result = withContext(Dispatchers.IO) {
                BackupManager.stageBackup(context, uri).mapCatching { file ->
                    try {
                        file to BackupManager.inspectArchive(file)
                    } catch (e: Throwable) {
                        BackupManager.discardStagedBackup(file)
                        throw e
                    }
                }
            }
            if (result.isSuccess) {
                busyOp = null
                val staged = result.getOrThrow()
                BackupManager.discardStagedBackup(pendingImport?.first)
                pendingImport = staged
                return@launch
            }
            // 用户若在完整备份恢复入口误选了皮肤/布局配置包 ZIP，自动识别并分流到配置包导入弹窗。
            val skinPkgRes = withContext(Dispatchers.IO) {
                StudioSkinPackageManager.inspectUri(context, uri)
            }
            busyOp = null
            if (skinPkgRes.isSuccess) {
                val preview = skinPkgRes.getOrThrow()
                StudioSkinPackageManager.discardPreview(importPkgPreview)
                importPkgPreview = preview
                message = "已识别为「皮肤与布局配置包」，请选择要套用的项"
            } else {
                val err = result.exceptionOrNull()
                message = "无法导入：${err?.message ?: "未知错误"}"
            }
        }
    }

    pendingImport?.let { (archiveFile, preview) ->
        BackupRestoreSelectDialog(
            archiveFile = archiveFile,
            preview = preview,
            onDismiss = {
                BackupManager.discardStagedBackup(archiveFile)
                pendingImport = null
            },
            onConfirm = { restoreOptions ->
                pendingImport = null
                busyOp = "import"
                message = null
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        BackupManager.importBackup(context, archiveFile, restoreOptions)
                    }
                    busyOp = null
                    message = result.fold(
                        onSuccess = { report ->
                            onThemeChanged()
                            formatBackupRestoreResult(report)
                        },
                        onFailure = { "恢复失败：${it.message ?: "未知错误"}" }
                    )
                }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("备份与配置包", modifier = Modifier.settingsSearchTitleAnchor("备份与配置包")) },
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
                    val mediaSizeText = localSizes?.let { "（约 ${formatBackupBytes(it.appearanceMediaBytes)}）" }.orEmpty()
                    val cellSizeText = localSizes?.let { "（约 ${formatBackupBytes(it.cellDictionariesBytes)}）" }.orEmpty()
                    val personalSizeText = localSizes?.let { "（约 ${formatBackupBytes(it.personalBytes)}）" }.orEmpty()
                    SettingsToggleItem(
                        icon = Icons.TwoTone.Palette,
                        title = "包含皮肤、字体与按键音效",
                        subtitle = "自定义皮肤贴图、已存槽位、字体文件与音效包$mediaSizeText，关闭可显著减小备份体积",
                        checked = includeAppearanceMedia,
                        onCheckedChange = { includeAppearanceMedia = it; BackupChoices.setIncludeAppearanceMedia(context, it) }
                    )
                    SettingsToggleItem(
                        icon = Icons.TwoTone.MenuBook,
                        title = "包含分类词库",
                        subtitle = "已下载或导入的分类词库$cellSizeText",
                        checked = includeCellDictionaries,
                        onCheckedChange = { includeCellDictionaries = it; BackupChoices.setIncludeCellDictionaries(context, it) }
                    )
                    SettingsToggleItem(
                        icon = Icons.TwoTone.Person,
                        title = "包含个人词库与学习数据",
                        subtitle = "自造词、英文词库/固定词、词频及在线语音配置$personalSizeText（恢复时会覆盖本机已有学习记录；含接口密钥，请妥善保管）",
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
                        text = "基础设置（含悬浮语音键盘）、自定义布局、双拼与自定义辅助码、外部方案配置、打字统计、常用语与固定剪贴板总会导出（通常不到 1 MB）；不含插件、离线模型、外部方案本体、剪贴板图片与密码。上方开关同时作用于 WebDAV 云备份，导入时可再次按需勾选。",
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
                                    exportLauncher.launch("CJ输入法备份-$date.zip")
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
                        runCatching { context.startActivity(Intent.createChooser(intent, "分享 CJ输入法 配置包")) }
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
                        val backupHint = if (applied.backupSlotName != null) "，已备份原皮肤" else ""
                        pkgMessage = "已导入「${activePkgPreview.skinName}」$layoutHint$backupHint"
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

    const val KEY_INCLUDE_APPEARANCE_MEDIA = "backup_include_appearance_media"
    fun includeAppearanceMedia(context: android.content.Context): Boolean =
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_INCLUDE_APPEARANCE_MEDIA, true)
    fun setIncludeAppearanceMedia(context: android.content.Context, include: Boolean) {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_INCLUDE_APPEARANCE_MEDIA, include).apply()
    }

    const val KEY_INCLUDE_CELL_DICTIONARIES = "backup_include_cell_dictionaries"
    fun includeCellDictionaries(context: android.content.Context): Boolean =
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_INCLUDE_CELL_DICTIONARIES, true)
    fun setIncludeCellDictionaries(context: android.content.Context, include: Boolean) {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_INCLUDE_CELL_DICTIONARIES, include).apply()
    }
}

@Composable
internal fun BackupRestoreSelectDialog(
    archiveFile: java.io.File,
    preview: BackupManager.BackupArchivePreview,
    title: String = "选择要恢复的内容",
    onDismiss: () -> Unit,
    onConfirm: (BackupManager.BackupOptions) -> Unit,
) {
    var restoreSettings by remember(archiveFile) { mutableStateOf(preview.hasSettings) }
    var restoreMedia by remember(archiveFile) { mutableStateOf(preview.hasAppearanceMedia) }
    var restoreCells by remember(archiveFile) { mutableStateOf(preview.hasCellDictionaries) }
    var restorePersonal by remember(archiveFile) { mutableStateOf(preview.hasPersonal) }
    var restoreClipboard by remember(archiveFile) { mutableStateOf(preview.hasClipboard) }
    val anythingSelected = (preview.hasSettings && restoreSettings) ||
        (preview.hasAppearanceMedia && restoreMedia) ||
        (preview.hasCellDictionaries && restoreCells) ||
        (preview.hasPersonal && restorePersonal) ||
        (preview.hasClipboard && restoreClipboard)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "勾选的项目将覆盖本机对应数据，未勾选的项目保持现状；剪贴板历史按合并导入，常用语随剪贴板模块恢复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (preview.hasSettings) {
                    ImportOptionCheckRow(
                        label = "基础设置与布局（${formatBackupBytes(preview.settingsBytes)}）",
                        checked = restoreSettings,
                        onCheckedChange = { restoreSettings = it },
                    )
                }
                if (preview.hasAppearanceMedia) {
                    ImportOptionCheckRow(
                        label = "皮肤、字体与按键音效（${formatBackupBytes(preview.appearanceMediaBytes)}）",
                        checked = restoreMedia,
                        onCheckedChange = { restoreMedia = it },
                    )
                }
                if (preview.hasCellDictionaries) {
                    ImportOptionCheckRow(
                        label = "分类词库（${formatBackupBytes(preview.cellDictionariesBytes)}）",
                        checked = restoreCells,
                        onCheckedChange = { restoreCells = it },
                    )
                }
                if (preview.hasPersonal) {
                    ImportOptionCheckRow(
                        label = "个人词库与学习数据（${formatBackupBytes(preview.personalBytes)}，将覆盖本机学习记录）",
                        checked = restorePersonal,
                        onCheckedChange = { restorePersonal = it },
                    )
                }
                if (preview.hasClipboard) {
                    ImportOptionCheckRow(
                        label = "剪贴板与常用语（${formatBackupBytes(preview.clipboardBytes)}）",
                        checked = restoreClipboard,
                        onCheckedChange = { restoreClipboard = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = anythingSelected,
                onClick = {
                    onConfirm(
                        BackupManager.BackupOptions(
                            includeSettings = restoreSettings,
                            includeAppearanceMedia = restoreMedia,
                            includeCellDictionaries = restoreCells,
                            includePersonal = restorePersonal,
                            includeClipboard = restoreClipboard,
                        )
                    )
                },
            ) { Text("覆盖并恢复") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

internal fun formatBackupRestoreResult(report: BackupManager.BackupImportReport): String =
    when (val clip = report.clipboardStatus) {
        BackupManager.ClipboardRestoreStatus.Absent -> "恢复完成，已选项已生效"
        BackupManager.ClipboardRestoreStatus.TooLarge ->
            "恢复完成，但备份中的剪贴板数据过大未导入，请保留原备份"
        is BackupManager.ClipboardRestoreStatus.Failed ->
            "恢复完成，但剪贴板恢复失败，请保留原备份"
        is BackupManager.ClipboardRestoreStatus.Imported -> {
            if (clip.notSaved == 0 && clip.trimmed == 0) {
                if (clip.added > 0 || clip.existing > 0) {
                    "恢复完成，已选项已生效（剪贴板新增 ${clip.added} 条，已有 ${clip.existing} 条）"
                } else {
                    "恢复完成，已选项已生效"
                }
            } else {
                val extra = buildList {
                    if (clip.notSaved > 0) add("未保存 ${clip.notSaved} 条")
                    if (clip.trimmed > 0) add("超上限清理 ${clip.trimmed} 条")
                }.joinToString("，")
                "恢复完成，但剪贴板部分记录未保存（新增 ${clip.added} 条，已有 ${clip.existing} 条，$extra），请保留原备份"
            }
        }
    }

@Composable
private fun ImportOptionCheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

internal fun formatBackupBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    bytes > 0L -> "$bytes B"
    else -> "0 KB"
}
