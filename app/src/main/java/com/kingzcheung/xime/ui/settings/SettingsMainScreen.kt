package com.kingzcheung.xime.ui.settings

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.twotone.MenuBook
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.twotone.AppSettingsAlt
import androidx.compose.material.icons.twotone.Backup
import androidx.compose.material.icons.twotone.CloudDownload
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.Draw
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material.icons.twotone.Info
import androidx.compose.material.icons.twotone.KeyboardAlt
import androidx.compose.material.icons.twotone.Language
import androidx.compose.material.icons.twotone.MoreHoriz
import androidx.compose.material.icons.twotone.Storefront
import androidx.compose.material.icons.twotone.ToggleOn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SkinExportOptions
import com.kingzcheung.xime.settings.SkinImportPreview
import com.kingzcheung.xime.settings.StudioSkinPackageManager
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)
@Composable
fun SettingsMainContent(
    onNavigateToSchema: () -> Unit,
    onNavigateToMarket: () -> Unit = {},
    onNavigateToTheme: () -> Unit,
    onNavigateToKeyEffect: () -> Unit,
    onNavigateToLayoutDisplay: () -> Unit,
    onNavigateToDictionary: () -> Unit,
    onNavigateToPlugins: () -> Unit,
    onNavigateToModelLocal: () -> Unit = {},
    onNavigateToHandwritingTraining: () -> Unit = {},
    onNavigateToSmartPrediction: () -> Unit,
    onNavigateToSpeechToText: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToClipboard: () -> Unit = {},
    onNavigateToBackup: () -> Unit = {},
    onNavigateToHardwareKeyboard: () -> Unit = {},
    onNavigateToLanguages: () -> Unit = {},
    onNavigateToRoute: (String) -> Unit = {},
    onThemeChanged: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var entryStatus by remember { mutableStateOf(readMainEntryStatus(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // 实时监听偏好与自定义皮肤变更，让首页键盘总览始终反映最新配置。
    var prefRev by remember { mutableIntStateOf(0) }
    val inputSettings = rememberKeyboardInputPreferences()
    val customStyle = rememberKeyCustomStyleConfig()
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> prefRev++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            prefRev++
            while (true) {
                entryStatus = readMainEntryStatus(context)
                kotlinx.coroutines.delay(500)
            }
        }
    }

    val waitingModelBytes by com.kingzcheung.xime.model.DefaultModelInstaller.waitingForWifiBytes.collectAsState()
    val updateState by com.kingzcheung.xime.update.AppUpdater.state.collectAsState()
    LaunchedEffect(Unit) { com.kingzcheung.xime.update.AppUpdater.checkIfDue(context) }
    var showReleaseNotesNotice by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        showReleaseNotesNotice = withContext(Dispatchers.IO) {
            com.kingzcheung.xime.update.ReleaseNotes.shouldPromptNow(context)
        }
    }

    // 皮肤与布局配置包导出 / 导入状态
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var pendingExportOptions by remember { mutableStateOf<SkinExportOptions?>(null) }
    var importPreview by remember { mutableStateOf<SkinImportPreview?>(null) }
    var packageBusy by remember { mutableStateOf(false) }

    val savePackageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val opts = pendingExportOptions
        pendingExportOptions = null
        if (uri != null && opts != null) {
            packageBusy = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    StudioSkinPackageManager.exportToUri(context, uri, customStyle, opts)
                }
                packageBusy = false
                res.onSuccess { stats ->
                    val parts = buildList {
                        if (stats.imageCount > 0) add("${stats.imageCount} 张贴图")
                        if (stats.fontCount > 0) add("${stats.fontCount} 个字体")
                        if (stats.layoutCount > 0) add("${stats.layoutCount} 个自定义布局")
                    }
                    val detail = if (parts.isEmpty()) "" else "（含 ${parts.joinToString("，")}）"
                    Toast.makeText(context, "已导出配置包$detail", Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(context, "导出失败：${err.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val pickImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            packageBusy = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    StudioSkinPackageManager.inspectUri(context, uri)
                }
                packageBusy = false
                res.onSuccess { preview ->
                    StudioSkinPackageManager.discardPreview(importPreview)
                    importPreview = preview
                }.onFailure { err ->
                    Toast.makeText(context, "无法读取配置包：${err.message ?: "格式错误"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeBottomDp = with(density) { imeBottomPx.toDp() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    TypingStatsTitleEntry { onNavigateToRoute(SettingsRoutes.TypingStats) }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作")
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("导出皮肤与布局配置包") },
                                leadingIcon = { Icon(Icons.Outlined.FileUpload, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showExportDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("导入配置包 (.zip)") },
                                leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    pickImportLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("自定义布局管理") },
                                leadingIcon = { Icon(Icons.Outlined.DashboardCustomize, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    context.startActivity(Intent(context, com.kingzcheung.xime.CustomLayoutActivity::class.java))
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    navigationIconContentColor = Color.Unspecified,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier
                .settingsGutterScroll(listState, scrollBehavior.nestedScrollConnection)
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .consumeWindowInsets(innerPadding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 4.dp,
                bottom = maxOf(innerPadding.calculateBottomPadding(), imeBottomDp) + 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "search_bar") {
                SettingsSearchField(searchQuery, { searchQuery = it })
            }

            if (searchQuery.isNotBlank()) {
                item(key = "search_results") {
                    SettingsSearchResults(searchQuery) { entry ->
                        if (entry.target == SEARCH_TARGET_CUSTOM_LAYOUT) {
                            context.startActivity(Intent(context, com.kingzcheung.xime.CustomLayoutActivity::class.java))
                        } else {
                            onNavigateToRoute(entry.target)
                        }
                    }
                }
            } else {
                // 状态提示条（仅在需要时出现）
                if (waitingModelBytes > 0) {
                    item(key = "wifi_model") {
                        SettingsSection(title = stringResource(R.string.section_model_download), searchKey = "模型下载") {
                            SettingsItem(
                                icon = Icons.TwoTone.CloudDownload,
                                title = stringResource(R.string.item_wait_wifi_title),
                                searchKey = "等连上 Wi-Fi 再下载模型",
                                subtitle = stringResource(R.string.item_wait_wifi_summary, formatModelMegabytes(waitingModelBytes)),
                                status = stringResource(R.string.status_wait_wifi),
                                statusTone = SettingsStatusTone.WARNING,
                                onClick = { com.kingzcheung.xime.model.DefaultModelInstaller.allowMeteredDownload(context) },
                            )
                        }
                    }
                }
                pendingUpdate(updateState)?.let { release ->
                    item(key = "app_update") { AppUpdateHomeNotice(release, onNavigateToAbout) }
                }
                if (showReleaseNotesNotice) {
                    item(key = "release_notes") {
                        ReleaseNotesHomeNotice(
                            onOpen = {
                                showReleaseNotesNotice = false
                                onNavigateToRoute(SettingsRoutes.ReleaseNotes)
                            },
                            onDismiss = {
                                showReleaseNotesNotice = false
                                com.kingzcheung.xime.update.ReleaseNotes.markSeen(context)
                            },
                        )
                    }
                }
                if (!entryStatus.imeEnabled || !entryStatus.imeSelected) {
                    item(key = "ime_setup") {
                        SettingsSection {
                            SettingsItem(
                                icon = Icons.TwoTone.AppSettingsAlt,
                                title = stringResource(R.string.item_enable_ime_title),
                                searchKey = "启用输入法",
                                subtitle = stringResource(R.string.item_enable_ime_summary),
                                status = if (entryStatus.imeEnabled) stringResource(R.string.status_set) else stringResource(R.string.status_not_set),
                                statusTone = if (entryStatus.imeEnabled) SettingsStatusTone.OK else SettingsStatusTone.WARNING,
                                onClick = { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 56.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                            SettingsItem(
                                icon = Icons.TwoTone.ToggleOn,
                                title = stringResource(R.string.item_select_ime_title),
                                searchKey = "选择输入法",
                                subtitle = stringResource(R.string.item_select_ime_summary),
                                status = if (entryStatus.imeSelected) stringResource(R.string.status_set) else stringResource(R.string.status_not_set),
                                statusTone = if (entryStatus.imeSelected) SettingsStatusTone.OK else SettingsStatusTone.WARNING,
                                onClick = {
                                    val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager
                                    imm.showInputMethodPicker()
                                },
                            )
                        }
                    }
                }

                // 核心：交互式实时键盘预览画布（点击 4 个真实分区直接进入对应二级设置页）
                item(key = "spatial_canvas") {
                    SpatialHomeKeyboardCanvas(
                        context = context,
                        tick = prefRev,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        onOpenZone = { zone -> onNavigateToRoute(SettingsRoutes.zone(zone.key)) },
                    )
                }

                // 皮肤/布局配置包与自定义布局快捷操作条
                item(key = "quick_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showExportDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("导出配置包", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                pickImportLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("导入配置包", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }

                // 非空间功能模块：键盘下方双列紧凑卡片入口
                item(key = "non_spatial_header") {
                    Text(
                        text = "功能与系统",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                    )
                }

                item(key = "module_grid") {
                    val modules = listOf(
                        HomeModuleItem(
                            icon = Icons.TwoTone.Language,
                            title = stringResource(R.string.item_languages_title),
                            subtitle = "方案、双拼与中英",
                            onClick = onNavigateToLanguages,
                        ),
                        HomeModuleItem(
                            icon = Icons.AutoMirrored.TwoTone.MenuBook,
                            title = stringResource(R.string.item_dictionary_title),
                            subtitle = "短语、词库与查词",
                            onClick = onNavigateToDictionary,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.GraphicEq,
                            title = stringResource(R.string.item_speech_title),
                            subtitle = if (entryStatus.sttEnabled) "已启用语音输入" else "离线与在线听写",
                            badge = if (entryStatus.sttEnabled) "开" else null,
                            badgePositive = entryStatus.sttEnabled,
                            onClick = onNavigateToSpeechToText,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.ContentPaste,
                            title = stringResource(R.string.item_clipboard_title),
                            subtitle = "面板、收藏与同步",
                            onClick = onNavigateToClipboard,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.Draw,
                            title = stringResource(R.string.item_handwriting_title),
                            subtitle = "笔迹、停顿与模型",
                            onClick = { onNavigateToRoute(SettingsRoutes.Handwriting) },
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.KeyboardAlt,
                            title = stringResource(R.string.item_hardware_title),
                            subtitle = if (entryStatus.keyboardConnected) "实体键盘已连接" else "外接与蓝牙键盘",
                            badge = if (entryStatus.keyboardConnected) "已连" else null,
                            badgePositive = entryStatus.keyboardConnected,
                            onClick = onNavigateToHardwareKeyboard,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.Storefront,
                            title = stringResource(R.string.item_extensions_title),
                            subtitle = "方案、模型与插件",
                            onClick = onNavigateToMarket,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.Backup,
                            title = "备份与恢复",
                            subtitle = "整机配置导出迁移",
                            onClick = onNavigateToBackup,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.MoreHoriz,
                            title = stringResource(R.string.item_other_title),
                            subtitle = "性能、省电与统计",
                            onClick = { onNavigateToRoute(SettingsRoutes.Other) },
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.Info,
                            title = stringResource(R.string.item_about_title),
                            subtitle = "版本、更新与日志",
                            onClick = onNavigateToAbout,
                        ),
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        modules.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEach { mod ->
                                    HomeModuleCard(
                                        item = mod,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExportDialog) {
        ZonePackageExportDialog(
            context = context,
            customStyle = customStyle,
            prefRev = prefRev,
            busy = packageBusy,
            onDismiss = { showExportDialog = false },
            onShare = { opts ->
                showExportDialog = false
                packageBusy = true
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        StudioSkinPackageManager.exportForShare(context, customStyle, opts)
                    }
                    packageBusy = false
                    res.onSuccess { (shareUri, _) ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(Intent.createChooser(intent, "分享 CJIME 配置包")) }
                    }.onFailure { err ->
                        Toast.makeText(context, "打包失败：${err.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onSaveFile = { opts ->
                showExportDialog = false
                pendingExportOptions = opts
                savePackageLauncher.launch(StudioSkinPackageManager.suggestedFileName(opts.skinName))
            },
        )
    }

    val preview = importPreview
    if (preview != null) {
        ZonePackageImportDialog(
            preview = preview,
            busy = packageBusy,
            onDismiss = {
                StudioSkinPackageManager.discardPreview(preview)
                importPreview = null
            },
            onConfirm = { opts ->
                packageBusy = true
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        StudioSkinPackageManager.applyImportedPackageDetailed(context, preview, opts)
                    }
                    packageBusy = false
                    importPreview = null
                    res.onSuccess { applied ->
                        prefRev++
                        onThemeChanged()
                        val layoutHint = if (applied.importedLayoutNames.isNotEmpty()) {
                            "，已导入布局：${applied.importedLayoutNames.joinToString("、")}"
                        } else ""
                        Toast.makeText(context, "已导入「${preview.skinName}」$layoutHint", Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        Toast.makeText(context, "导入失败：${err.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }
}

private data class HomeModuleItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val badge: String? = null,
    val badgePositive: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
private fun HomeModuleCard(
    item: HomeModuleItem,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = item.onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.badge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (item.badgePositive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ) {
                            Text(
                                text = item.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.badgePositive) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 首页入口右侧的状态：输入法启用/选中、实体键盘连接、当前主题。 */
internal data class MainEntryStatus(
    val imeEnabled: Boolean = false,
    val imeSelected: Boolean = false,
    val keyboardConnected: Boolean = false,
    val themeName: String = "",
    val sttEnabled: Boolean = false,
)

internal fun readMainEntryStatus(context: android.content.Context): MainEntryStatus {
    val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    val input = context.getSystemService(android.content.Context.INPUT_SERVICE) as? android.hardware.input.InputManager
    val devices: List<android.view.InputDevice> =
        input?.let { manager -> manager.inputDeviceIds.map { id -> manager.getInputDevice(id) }.filterNotNull() }.orEmpty()
    val theme = com.kingzcheung.xime.ui.theme.KeyboardThemes.getThemeById(SettingsPreferences.getKeyboardTheme(context)).name
    val glass = com.kingzcheung.xime.settings.FrostedGlassPreferences.read(context).enabled
    return MainEntryStatus(
        imeEnabled = imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true,
        imeSelected = isCyimeSelected(context),
        keyboardConnected = com.kingzcheung.xime.service.hasPhysicalTextKeyboard(
            devices,
            com.kingzcheung.xime.settings.HardwareKeyboardPreferences.typedKeyboards(context),
        ),
        themeName = if (glass) context.getString(R.string.status_glass_suffix, theme) else theme,
        sttEnabled = SettingsPreferences.isSttEnabled(context),
    )
}

/** 下载提示里的大小：和模型管理里写的 MB 一样按 1024 × 1024 字节算，取整。 */
internal fun formatModelMegabytes(bytes: Long): String = "${(bytes + 524_288) / 1_048_576} MB"

/** 首页上直接开关统计时让标题栏的小字跟着出现、消失（它平时只在回到前台时重读）。 */
private val typingStatsSwitched = mutableIntStateOf(0)

/** 标题栏右边一行小字：今天打了多少字，点进打字统计。关掉统计后不显示。 */
@Composable
private fun TypingStatsTitleEntry(onClick: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var summary by remember { mutableStateOf<com.kingzcheung.xime.stats.TypingStatsData?>(null) }
    LaunchedEffect(lifecycle, typingStatsSwitched.intValue) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            summary = if (!com.kingzcheung.xime.stats.TypingStats.isEnabled(context)) {
                null
            } else {
                withContext(Dispatchers.IO) { com.kingzcheung.xime.stats.TypingStats.snapshot(context) }
            }
        }
    }
    val stats = summary ?: return
    val today = com.kingzcheung.xime.stats.TypingStats.today()
    TextButton(onClick = onClick) {
        Text(
            "今天 ${com.kingzcheung.xime.stats.TypingStatsText.count(stats.chars(today))} 字",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}
