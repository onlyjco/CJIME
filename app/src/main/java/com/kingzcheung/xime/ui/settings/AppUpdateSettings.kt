package com.kingzcheung.xime.ui.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.twotone.NewReleases
import androidx.compose.material.icons.twotone.SystemUpdate
import androidx.compose.material.icons.twotone.Update
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.update.AppRelease
import com.kingzcheung.xime.update.AppUpdateCatalog
import com.kingzcheung.xime.update.AppUpdateState
import com.kingzcheung.xime.update.AppUpdater

/** 设置首页要提示的新版本：查到了、正在下或已下好但还没装。 */
internal fun pendingUpdate(state: AppUpdateState): AppRelease? = when (state) {
    is AppUpdateState.Available -> state.release
    is AppUpdateState.Downloading -> state.release
    is AppUpdateState.ReadyToInstall -> state.release
    else -> null
}

private fun updateSubtitle(state: AppUpdateState): String {
    val current = BuildConfig.VERSION_NAME
    return when (state) {
        AppUpdateState.Idle -> "现在是 $current，点一下查最新正式版"
        AppUpdateState.Checking -> "正在检查…"
        is AppUpdateState.UpToDate -> when (state.latest) {
            null -> "还没有正式版"
            else -> "已是最新：现在是 $current，最新正式版是 ${state.latest}"
        }
        is AppUpdateState.Available -> state.release.asset?.let { asset ->
            val sizePart = if (asset.sizeBytes > 0L) "（${formatModelMegabytes(asset.sizeBytes)}）" else ""
            "${state.release.version}$sizePart，点一下下载"
        } ?: if (AppUpdater.privateBuild) "${state.release.version} 已发布，点一下打开发布页"
        else "${state.release.version} 没有适合这台设备的安装包，点一下打开发布页"
        is AppUpdateState.Downloading -> {
            val total = if (state.total > 0) " / ${formatModelMegabytes(state.total)}" else ""
            "正在下载 ${state.release.version}：${formatModelMegabytes(state.downloaded)}$total，点一下暂停"
        }
        is AppUpdateState.ReadyToInstall -> "${state.release.version} 已下载，点一下安装"
        is AppUpdateState.Failed -> "${state.message}，点一下重试"
    }
}

private fun updateStatus(state: AppUpdateState): Pair<String, SettingsStatusTone>? = when (state) {
    AppUpdateState.Idle -> null
    AppUpdateState.Checking -> "检查中" to SettingsStatusTone.NEUTRAL
    is AppUpdateState.UpToDate -> "已是最新" to SettingsStatusTone.OK
    is AppUpdateState.Available -> "新版本" to SettingsStatusTone.OK
    is AppUpdateState.Downloading ->
        (if (state.total > 0) "${(state.downloaded * 100 / state.total).coerceIn(0, 100)}%" else "下载中") to SettingsStatusTone.NEUTRAL
    is AppUpdateState.ReadyToInstall -> "可安装" to SettingsStatusTone.OK
    is AppUpdateState.Failed -> "失败" to SettingsStatusTone.WARNING
}

/** 关于页「版本更新」：检查更新、自动检查更新与版本更新内容统一归口在此。 */
@Composable
internal fun AppUpdateSection(
    onNavigateToReleaseNotes: () -> Unit = {},
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val state by AppUpdater.state.collectAsState()
    var autoCheck by remember { mutableStateOf(AppUpdater.isAutoCheckEnabled(context)) }
    var meteredConfirm by remember { mutableStateOf<AppRelease?>(null) }

    // 用户在「关于」页直接看到更新版本（含手动检查或开始下载）时立即消掉键盘红标，防止看完回到键盘反而变红。
    androidx.compose.runtime.LaunchedEffect(state) {
        val seenVersion = when (val s = state) {
            is AppUpdateState.Available -> s.release.version
            is AppUpdateState.Downloading -> s.release.version
            is AppUpdateState.ReadyToInstall -> s.release.version
            else -> null
        }
        if (seenVersion != null) {
            AppUpdater.markUpdateBadgeSeen(context, seenVersion)
        }
    }

    fun startDownload(release: AppRelease) {
        if (release.asset == null) uriHandler.openUri(release.pageUrl)
        else if (AppUpdater.isMeteredNetwork(context)) meteredConfirm = release
        else AppUpdater.download(context, release)
    }

    SettingsSection(title = "版本更新") {
        if (AppUpdater.supported) {
            val status = updateStatus(state)
            SettingsItem(
                icon = Icons.TwoTone.SystemUpdate,
                title = "检查更新",
                subtitle = updateSubtitle(state),
                status = status?.first,
                statusTone = status?.second ?: SettingsStatusTone.NEUTRAL,
                onClick = {
                    when (val current = state) {
                        AppUpdateState.Checking -> Unit
                        is AppUpdateState.Available -> startDownload(current.release)
                        is AppUpdateState.Downloading -> AppUpdater.cancelDownload()
                        is AppUpdateState.ReadyToInstall -> if (!AppUpdater.install(context, current.file)) {
                            com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, "请允许 CJ输入法 安装应用，回来后再点一次「检查更新」", Toast.LENGTH_LONG).show()
                        }
                        is AppUpdateState.Failed -> current.release?.let { startDownload(it) } ?: AppUpdater.check(context)
                        else -> AppUpdater.check(context)
                    }
                },
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 56.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            SettingsToggleItem(
                icon = Icons.TwoTone.Update,
                title = "自动检查更新",
                subtitle = "有新版本时在键盘与设置提示，不自动下载",
                checked = autoCheck,
                onCheckedChange = { enabled ->
                    autoCheck = enabled
                    AppUpdater.setAutoCheckEnabled(context, enabled)
                },
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 56.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
        }
        SettingsItem(
            icon = Icons.TwoTone.NewReleases,
            title = "更新内容",
            subtitle = "查看各版本更新日志与改进记录",
            showArrow = true,
            onClick = onNavigateToReleaseNotes,
        )
    }

    meteredConfirm?.let { release ->
        AlertDialog(
            onDismissRequest = { meteredConfirm = null },
            title = { Text("用移动数据下载？") },
            text = {
                val sizeBytes = release.asset?.sizeBytes ?: 0L
                val sizeDesc = if (sizeBytes > 0L) "约 ${formatModelMegabytes(sizeBytes)}" else "体积较大"
                Text("现在用的是移动数据，${release.version} 安装包$sizeDesc。")
            },
            confirmButton = {
                TextButton(onClick = {
                    meteredConfirm = null
                    AppUpdater.download(context, release)
                }) { Text("下载") }
            },
            dismissButton = {
                TextButton(onClick = { meteredConfirm = null }) { Text("等 Wi-Fi") }
            }
        )
    }
}

/** 进入设置首页时检测到新版本后主动弹出一次的更新内容弹窗（同一版本号仅主动弹一次，弹出即消键盘红标）。 */
@Composable
internal fun AppUpdateAvailableDialog(
    release: AppRelease,
    updateState: AppUpdateState,
    onDismiss: () -> Unit,
    previewOnly: Boolean = false,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var meteredConfirm by remember { mutableStateOf(false) }

    val activeDownloading = (updateState as? AppUpdateState.Downloading)?.takeIf { it.release.version == release.version }
    val activeReady = (updateState as? AppUpdateState.ReadyToInstall)?.takeIf { it.release.version == release.version }
    val activeFailed = (updateState as? AppUpdateState.Failed)?.takeIf { it.release?.version == release.version }
    val formattedNotes = remember(release.releaseNotes) {
        AppUpdateCatalog.formatReleaseNotesForDisplay(release.releaseNotes)
    }
    val sizeDesc = release.asset?.sizeBytes?.takeIf { it > 0L }?.let { formatModelMegabytes(it) }

    fun triggerUpdate() {
        if (previewOnly) {
            Toast.makeText(context, "调试预览模式：实际有新版时会在此直接开始下载更新", Toast.LENGTH_SHORT).show()
            onDismiss()
            return
        }
        when {
            activeDownloading != null -> AppUpdater.cancelDownload()
            activeReady != null -> {
                if (!AppUpdater.install(context, activeReady.file)) {
                    com.kingzcheung.xime.ui.i18n.UiToast.makeText(
                        context,
                        "请允许 CJ输入法 安装应用，回来后再点一次「立即安装」",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
            release.asset == null -> {
                runCatching { uriHandler.openUri(release.pageUrl) }
                onDismiss()
            }
            AppUpdater.isMeteredNetwork(context) -> meteredConfirm = true
            else -> AppUpdater.download(context, release)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .testTag("app-update-available-dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.TwoTone.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "发现新版本 ${release.version}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = "当前 ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (sizeDesc != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        ) {
                            Text(
                                text = "安装包 $sizeDesc",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 84.dp, max = 260.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "更新内容",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = formattedNotes.ifBlank {
                                "CJ输入法 ${release.version} 已发布，包含功能优化与体验改进，可点击下方查看完整发布说明。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                if (activeDownloading != null) {
                    val progress = if (activeDownloading.total > 0L) {
                        (activeDownloading.downloaded.toFloat() / activeDownloading.total.toFloat()).coerceIn(0f, 1f)
                    } else null
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (progress != null) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val totalText = if (activeDownloading.total > 0L) " / ${formatModelMegabytes(activeDownloading.total)}" else ""
                        Text(
                            text = "正在下载：${formatModelMegabytes(activeDownloading.downloaded)}$totalText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (activeFailed != null) {
                    Text(
                        text = activeFailed.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("稍后再说")
                    }
                    Button(
                        onClick = ::triggerUpdate,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = when {
                                activeDownloading != null -> "暂停下载"
                                activeReady != null -> "立即安装"
                                release.asset != null -> "立即更新"
                                else -> "查看发布页"
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                if (release.asset != null) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(
                            onClick = { runCatching { uriHandler.openUri(release.pageUrl) } },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            Text("在浏览器查看完整发布页", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }

    if (meteredConfirm) {
        AlertDialog(
            onDismissRequest = { meteredConfirm = false },
            title = { Text("用移动数据下载？") },
            text = {
                val desc = sizeDesc?.let { "约 $it" } ?: "体积较大"
                Text("现在用的是移动数据，${release.version} 安装包$desc。")
            },
            confirmButton = {
                TextButton(onClick = {
                    meteredConfirm = false
                    AppUpdater.download(context, release)
                }) { Text("下载") }
            },
            dismissButton = {
                TextButton(onClick = { meteredConfirm = false }) { Text("等 Wi-Fi") }
            },
        )
    }
}

/** 设置首页顶上的新版本提示，点了去关于页下载安装。 */
@Composable
internal fun AppUpdateHomeNotice(release: AppRelease, onOpen: () -> Unit) {
    SettingsSection(title = "版本更新") {
        SettingsItem(
            icon = Icons.TwoTone.SystemUpdate,
            title = "CJ输入法 ${release.version} 可以更新",
            subtitle = "现在是 ${BuildConfig.VERSION_NAME}，点这里到「关于」下载安装",
            status = "新版本",
            statusTone = SettingsStatusTone.OK,
            onClick = onOpen,
            showArrow = true,
        )
    }
}
