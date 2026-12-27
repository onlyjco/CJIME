package com.kingzcheung.xime.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.*
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.plugin.core.model.PluginCategory
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.settings.MarketPluginItem
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.viewmodel.PluginMarketViewModel
import com.kingzcheung.xime.viewmodel.PluginsSettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PluginsMarketTab(
    onInstalledDetail: (String) -> Unit,
    onNavigateToSpeechToText: () -> Unit = {},
    onNavigateToClipboardSync: () -> Unit = {},
) {
    val model: PluginMarketViewModel = viewModel()
    val pluginsViewModel: PluginsSettingsViewModel = viewModel()
    val state by model.uiState.collectAsStateWithLifecycle()
    val pluginsState by pluginsViewModel.uiState.collectAsStateWithLifecycle()
    val importMessage by pluginsViewModel.importMessage.collectAsState()
    val context = LocalContext.current
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        uris.forEach { pluginsViewModel.installPluginFromUri(it) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        model.refreshInstalled()
        pluginsViewModel.refreshPlugins()
    }
    val marketInstalledCount = state.plugins.count { it.installed }
    LaunchedEffect(state.installing, marketInstalledCount) {
        if (state.installing == null) {
            pluginsViewModel.refreshPlugins()
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, it, Toast.LENGTH_LONG).show()
            model.clearMessage()
            pluginsViewModel.refreshPlugins()
        }
    }
    LaunchedEffect(importMessage) {
        if (importMessage != null) {
            com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, importMessage.orEmpty(), Toast.LENGTH_SHORT).show()
            pluginsViewModel.consumeImportMessage()
            model.refreshInstalled()
        }
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var version by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val activeAsrPluginId = SettingsPreferences.getSttOnlinePluginId(context)
    val activeClipboardSyncPluginId = SettingsPreferences.getClipboardSyncPluginId(context)

    PullToRefreshBox(
        isRefreshing = state.refreshing && state.plugins.isEmpty(),
        onRefresh = {
            model.refresh()
            pluginsViewModel.refreshPlugins()
        },
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().settingsGutterScroll(listState),
            contentPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 4.dp + LocalKeyboardPreviewInset.current),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "plugin-tab-top") { Spacer(Modifier.height(0.dp)) }
            if (pluginsState.extensions.isNotEmpty()) {
                item(key = "section:installed-plugins") { MarketSectionLabel("已安装") }
                items(pluginsState.extensions, key = { "installed:${it.id}" }) { extension ->
                    ExtensionItem(
                        extension = extension,
                        pluginInstance = PluginManager.getPluginInstance(extension.id),
                        icon = pluginsState.icons[extension.id],
                        viewModel = pluginsViewModel,
                        onOpenMarketDetail = { onInstalledDetail(extension.id) },
                        isActive = when (extension.category) {
                            PluginCategory.ASR -> extension.id == activeAsrPluginId && SettingsPreferences.isPluginEnabled(context, extension.id)
                            PluginCategory.CLIPBOARD_SYNC -> extension.id == activeClipboardSyncPluginId
                            else -> false
                        },
                        onActivate = when (extension.category) {
                            PluginCategory.ASR -> onNavigateToSpeechToText
                            PluginCategory.CLIPBOARD_SYNC -> onNavigateToClipboardSync
                            else -> null
                        },
                    )
                }
            }
            item(key = "section:market-plugins") { MarketSectionLabel("插件市场") }
            if (state.plugins.isEmpty() && !state.refreshing) item {
                TextButton(onClick = model::refresh) { Text("目录暂不可用，点击重试") }
            }
            items(state.plugins, key = { it.plugin.id }) { item ->
                val plugin = item.plugin
                val current = plugin.resolvedVersion()
                val colors = pluginCategoryColors(plugin.pluginType)
                val open = {
                    selected = plugin.id
                    version = current?.version.orEmpty()
                }
                MarketStoreCard(
                    icon = pluginCategoryIcon(plugin.pluginType),
                    iconContainerColor = colors.first, iconContentColor = colors.second,
                    title = plugin.name.ifBlank { plugin.id }, subtitle = plugin.description,
                    metaLine = listOfNotNull(pluginCategoryLabel(plugin.pluginType), current?.version).joinToString(" | "),
                    versions = emptyList(), selectedVersion = "", onSelectVersion = {},
                    onCardClick = open,
                ) {
                    TextButton(onClick = open, enabled = state.installing != plugin.id) {
                        Text(when {
                            state.installing == plugin.id -> "安装中"
                            !item.compatible -> "不兼容"
                            item.hasUpdate -> "更新"
                            item.installed -> "已安装"
                            else -> "获取"
                        })
                    }
                }
            }
            item(key = "plugin-local-import") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("本地插件安装", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "选择 .xipk 插件包直接安装并管理",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.testTag("market-plugin-import"),
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("选择文件")
                        }
                    }
                }
            }
            if (state.source.isNotBlank()) item {
                Text("目录来源：${state.source}", style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(8.dp))
            }
        }
    }
    state.plugins.find { it.plugin.id == selected }?.let { item ->
        PluginMarketDialog(item, version, state.installing != null, { version = it }, { selected = null },
            onInstall = {
                item.plugin.versions.find { it.version == version }?.let { model.install(item, it) }
                selected = null
            },
            onManage = {
                selected = null
                onInstalledDetail(item.plugin.id)
            })
    }
}

@Composable
private fun PluginMarketDialog(
    item: MarketPluginItem, version: String, busy: Boolean, select: (String) -> Unit,
    close: () -> Unit, onInstall: () -> Unit, onManage: () -> Unit,
) {
    val plugin = item.plugin
    val installed = item.installed && item.installedVersion == version
    AlertDialog(
        onDismissRequest = close, title = { Text(plugin.name.ifBlank { plugin.id }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(plugin.description)
                MarketVersionSelector(plugin.versions.map { it.version }, version, select)
                if (plugin.warning.isNotBlank()) Text(plugin.warning)
                if (!item.compatible) Text("需要 CJ输入法 ${item.minAppVersion} 或更高版本")
                // 字幕插件随安装包带着，装它不联网；它没有接口和密钥。
                else if (!item.installed && plugin.id == com.kingzcheung.xime.ui.caption.CaptionPlugin.ID) Text("装好后键盘菜单里有「字幕」，设置在这个插件的那一页。不用联网。")
                else if (!item.installed && plugin.pluginType == "tool") Text("装好后在键盘菜单里；接口和密钥在这个插件的设置里。")
                else if (!item.installed) Text("装好后可在上方「已安装」直接启用、配置或卸载。")
            }
        },
        confirmButton = {
            TextButton(
                onClick = if (installed) onManage else onInstall,
                enabled = installed || (!busy && item.compatible && plugin.versions.any { it.version == version }),
            ) { Text(if (installed) "打开设置" else "安装此版本") }
        },
        dismissButton = { TextButton(onClick = close) { Text("关闭") } },
    )
}
