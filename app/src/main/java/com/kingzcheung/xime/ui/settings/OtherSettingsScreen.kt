package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.BatterySaver
import androidx.compose.material.icons.twotone.BugReport
import androidx.compose.material.icons.twotone.QueryStats
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.theme.MaterialLevel
import com.kingzcheung.xime.ui.theme.VisualStyles
import com.kingzcheung.xime.ui.theme.visualMaterial
import com.kingzcheung.xime.util.FileLogger

/**
 * 首页「通用与系统」：界面语言、打字统计、后台防清理与诊断设备信息。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtherSettingsContent(onBack: () -> Unit, onNavigateToRoute: (String) -> Unit) {
    val context = LocalContext.current
    val backgroundSteps = remember {
        com.kingzcheung.xime.platform.OemBackgroundGuide.steps(
            com.kingzcheung.xime.platform.AndroidPlatform.vendor,
            com.kingzcheung.xime.platform.AndroidPlatform.rom,
        )
    }
    var verboseLoggingEnabled by remember {
        mutableStateOf(SettingsPreferences.isVerboseLoggingEnabled(context))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("通用与系统", modifier = Modifier.settingsSearchTitleAnchor("通用与系统")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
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
            SettingsSection(title = stringResource(R.string.section_system), searchKey = "通用与系统", content = {
                AppLanguageItem()
                HorizontalDivider(
                    modifier = Modifier.padding(start = 56.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                SettingsItem(
                    icon = Icons.TwoTone.QueryStats,
                    title = "打字统计", searchKey = "打字统计",
                    subtitle = "只在本机记字数、速度和码长，不记内容",
                    onClick = { onNavigateToRoute(SettingsRoutes.TypingStats) },
                    showArrow = true
                )
            })
            backgroundSteps?.let { steps ->
                SettingsSection(title = "后台", content = {
                    SettingsItem(
                        icon = Icons.TwoTone.BatterySaver,
                        title = "防止被系统清理",
                        subtitle = steps,
                        onClick = { com.kingzcheung.xime.platform.OemBackgroundGuide.open(context) },
                        showArrow = true,
                    )
                })
            }
            SettingsSection(title = "诊断与日志", content = {
                SettingsItem(
                    icon = Icons.TwoTone.BugReport,
                    title = "日志查看器",
                    searchKey = "日志查看器",
                    subtitle = "查看或导出运行日志，便于排查异常",
                    onClick = { onNavigateToRoute(SettingsRoutes.LogViewer) },
                    showArrow = true,
                )
                if (BuildConfig.DEBUG) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    SettingsToggleItem(
                        icon = Icons.TwoTone.BugReport,
                        title = "调试日志",
                        subtitle = "记录更详细的调试信息",
                        checked = verboseLoggingEnabled,
                        onCheckedChange = { enabled ->
                            verboseLoggingEnabled = enabled
                            SettingsPreferences.setVerboseLoggingEnabled(context, enabled)
                            FileLogger.setVerboseLoggingEnabled(enabled)
                        },
                    )
                }
            })
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .visualMaterial(VisualStyles.current, 12.dp, level = MaterialLevel.RAISED)
                        .padding(16.dp),
                ) {
                    Text(
                        text = "设备信息",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OtherDeviceInfoRow(label = "系统版本", value = AppInfo.androidVersion)
                    OtherDeviceInfoRow(label = "设备型号", value = AppInfo.deviceModel)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun OtherDeviceInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
