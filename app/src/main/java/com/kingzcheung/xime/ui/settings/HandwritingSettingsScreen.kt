package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.Inventory
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.FormulaDelimiter
import com.kingzcheung.xime.ui.keyboard.normalizeHandwritingPause
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences

/**
 * 手写的设置都放在这一页：停顿识别、边写边识别、公式标记、手写模型。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HandwritingSettingsContent(
    onBack: () -> Unit,
    onOpenModels: () -> Unit = {},
    onOpenTraining: () -> Unit = {},
    onOpenContribute: () -> Unit = {},
    devTools: Boolean = com.kingzcheung.xime.BuildConfig.DEV_TOOLS || com.kingzcheung.xime.BuildConfig.DEBUG,
) {
    val context = LocalContext.current
    val saved = rememberKeyboardInputPreferences()
    var settings by remember(saved) { mutableStateOf(saved) }
    Scaffold(
        modifier = Modifier.testTag("handwriting-settings"),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("手写", modifier = Modifier.settingsSearchTitleAnchor("手写")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSection(title = "手写", content = {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.settingsSearchAnchor("手写停顿识别", bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("手写停顿识别：${"%.1f".format(settings.handwritingPauseSeconds)} 秒")
                        Text("停笔这么久后开始识别", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Slider(
                            value = settings.handwritingPauseSeconds,
                            modifier = Modifier.testTag("handwriting-pause-slider"),
                            onValueChange = { settings = settings.copy(handwritingPauseSeconds = normalizeHandwritingPause(it)) },
                            onValueChangeFinished = { settings.save(context) },
                            valueRange = 0.1f..2.5f,
                            steps = 23,
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(Modifier.settingsSearchAnchor("手写边写边识别", bleed = 16.dp, bleedVertical = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("手写边写边识别", style = MaterialTheme.typography.titleSmall)
                            Text("每写一笔就识别，不用等停顿", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.HANDWRITING_LIVE)
                        }
                        Switch(
                            checked = settings.handwritingRecognizeWhileWriting,
                            colors = settingsSwitchColors(),
                            modifier = Modifier.testTag("handwriting-recognize-while-writing"),
                            onCheckedChange = {
                                settings = settings.copy(handwritingRecognizeWhileWriting = it)
                                settings.save(context)
                            },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Column(Modifier.settingsSearchAnchor("手写公式两边的标记", bleed = 16.dp, bleedVertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("手写公式两边的标记", style = MaterialTheme.typography.titleSmall)
                        Text("公式上屏时两边加的标记", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val formulaReady = remember { com.kingzcheung.xime.handwriting.FormulaRecognizer.isAvailable(context) }
                        if (!formulaReady) {
                            SettingsJumpText(
                                "下载公式手写模型后可用，见「手写 › 已安装的手写模型」。",
                                jumps = listOf("手写 › 已安装的手写模型"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FormulaDelimiter.entries.forEach { option ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { settings = settings.copy(formulaDelimiter = option); settings.save(context) }
                                    .padding(vertical = 4.dp)
                                    .testTag("formula-delimiter:${option.name}"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = settings.formulaDelimiter == option,
                                    onClick = { settings = settings.copy(formulaDelimiter = option); settings.save(context) },
                                )
                                Text(option.label)
                            }
                        }
                    }
                }
            })
            SettingsSection(title = "手写模型", content = {
                SettingsItem(
                    Icons.TwoTone.Inventory,
                    "已安装的手写模型",
                    "切换或删除手写模型",
                    onClick = onOpenModels,
                    showArrow = true,
                )
            })
        }
    }
}
