package com.kingzcheung.xime.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.CustomAuxCodeEntry
import com.kingzcheung.xime.settings.CustomAuxCodeManager
import com.kingzcheung.xime.settings.ExternalSchemaConfigManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 脱离页面生命周期串行写补丁并触发部署：防止用户点完立刻返回时取消协程，导致偏好已保存但 `.custom.yaml` 未写入。
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val auxCodeApplyScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

/**
 * 双拼辅助码：关 / 内置（自然码辅助码、小鹤形码）/ 用户导入的自定义辅助码，所有内置与自建 26 键双拼方案共用；
 * 改完在后台写方案补丁再重新部署（[SpellingPatches.apply]）。
 */
@Composable
internal fun DoublePinyinAuxCodeSetting(
    keyboardPrefs: KeyboardInputPreferences,
    onConfigureExternalSchema: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    var selectedId by remember(context) { mutableStateOf(SpellingPatches.selectedAuxCode(context)?.id) }
    var customEntries by remember(context) { mutableStateOf(CustomAuxCodeManager.list(context)) }
    var externalAuxTick by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        externalAuxTick++
    }
    val externalAuxSchemas by produceState<List<ExternalSchemaConfigManager.ExternalSchemaSummary>>(
        emptyList(),
        context,
        externalAuxTick,
    ) {
        value = withContext(Dispatchers.IO) {
            ExternalSchemaConfigManager.listConfigurableExternalSchemas(context)
                .filter { it.supportsAuxMode }
        }
    }
    var applyStatus by remember { mutableStateOf<String?>(null) }
    var applyToken by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<CustomAuxCodeEntry?>(null) }

    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SpellingPatches.AUX_CODE_KEY || key == CustomAuxCodeManager.PREF_KEY) {
                selectedId = SpellingPatches.selectedAuxCode(context)?.id
                customEntries = CustomAuxCodeManager.list(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun selectAndApply(id: String?, title: String?, customPrefixMsg: String? = null) {
        selectedId = id
        SpellingPatches.setAuxCodeId(appContext, id)
        if (id != null) {
            val prefs = SettingsPreferences.getPrefsPublic(appContext)
            if (!prefs.contains(KeyboardInputPreferences.DOUBLE_PINYIN_DIRECT_AUX_KEY)) {
                KeyboardInputPreferences.update(appContext) { copy(doublePinyinDirectAux = true) }
            }
        }
        val token = ++applyToken
        applyStatus = customPrefixMsg ?: if (id == null) "正在关闭并重新应用…" else "正在写入并应用「$title」…"
        auxCodeApplyScope.launch {
            val result = runCatching { SpellingPatches.apply(appContext) }
            withContext(Dispatchers.Main) {
                if (token == applyToken) {
                    applyStatus = if (result.isSuccess) {
                        if (id == null) "已提交关闭，切回键盘后生效"
                        else "${customPrefixMsg?.let { "$it；" } ?: ""}已提交应用，切回键盘稍等数秒即可生效"
                    } else {
                        "应用失败：${result.exceptionOrNull()?.message ?: "请稍后重试"}"
                    }
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        val token = ++applyToken
        applyStatus = "正在解析并导入辅助码表…"
        auxCodeApplyScope.launch {
            val importResult = CustomAuxCodeManager.importFromUri(appContext, uri)
            importResult.onSuccess { entry ->
                SpellingPatches.setAuxCodeId(appContext, entry.id)
                val prefs = SettingsPreferences.getPrefsPublic(appContext)
                if (!prefs.contains(KeyboardInputPreferences.DOUBLE_PINYIN_DIRECT_AUX_KEY)) {
                    KeyboardInputPreferences.update(appContext) { copy(doublePinyinDirectAux = true) }
                }
                val applyResult = runCatching { SpellingPatches.apply(appContext) }
                withContext(Dispatchers.Main) {
                    importing = false
                    customEntries = CustomAuxCodeManager.list(appContext)
                    selectedId = entry.id
                    if (token == applyToken) {
                        val filterNote = if (entry.skippedCount > 0) "（已跳过 ${entry.skippedCount} 条无效行）" else ""
                        applyStatus = if (applyResult.isSuccess) {
                            "已导入「${entry.title}」（${entry.entryCount} 条$filterNote）并提交应用，切回键盘稍等数秒即可生效"
                        } else {
                            "已导入「${entry.title}」，但应用失败：${applyResult.exceptionOrNull()?.message ?: "请稍后重试"}"
                        }
                    }
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    importing = false
                    val msg = err.message ?: "导入辅助码失败"
                    if (token == applyToken) applyStatus = "导入失败：$msg"
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val deleteTarget = pendingDelete
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除自定义辅助码") },
            text = { Text("确定删除「${deleteTarget.title}」吗？删除后将移除对应码表文件。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val wasSelected = selectedId == deleteTarget.id
                        pendingDelete = null
                        val token = ++applyToken
                        applyStatus = "正在删除「${deleteTarget.title}」…"
                        auxCodeApplyScope.launch {
                            CustomAuxCodeManager.delete(appContext, deleteTarget.id)
                            val applyResult = if (wasSelected) runCatching { SpellingPatches.apply(appContext) } else Result.success(Unit)
                            withContext(Dispatchers.Main) {
                                customEntries = CustomAuxCodeManager.list(appContext)
                                selectedId = SpellingPatches.selectedAuxCode(appContext)?.id
                                if (token == applyToken) {
                                    applyStatus = if (applyResult.isSuccess) {
                                        if (wasSelected) "已删除「${deleteTarget.title}」并关闭辅助码"
                                        else "已删除「${deleteTarget.title}」"
                                    } else {
                                        "已删除文件，重新应用失败：${applyResult.exceptionOrNull()?.message ?: "请稍后重试"}"
                                    }
                                }
                            }
                        }
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }

    val options = remember(customEntries) {
        buildList<SpellingPatches.AuxCodeSelection?> {
            add(null)
            SpellingPatches.AuxCode.entries.forEach { add(it.toSelection()) }
            customEntries.forEach { entry ->
                add(
                    SpellingPatches.AuxCodeSelection(
                        id = entry.id,
                        title = entry.title,
                        schemaId = entry.schemaId,
                        subtitle = entry.example.ifEmpty { "共 ${entry.entryCount} 条" },
                        isCustom = true,
                    ),
                )
            }
        }
    }

    Column(Modifier.fillMaxWidth().testTag("double-pinyin-aux-code")) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (externalAuxSchemas.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                externalAuxSchemas.forEach { ext ->
                    Surface(
                        onClick = { onConfigureExternalSchema(ext.schemaId) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth().testTag("external-aux-jump:${ext.schemaId}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "导入方案「${ext.displayName}」辅助码",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = ext.auxMode?.let { "当前：$it，点此切换直接 / 间接辅助" }
                                        ?: "点此进入方案配置，切换直接 / 间接辅助",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "前往配置",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
        Text("辅助码", style = MaterialTheme.typography.bodyLarge)
        SettingsJumpText(
            "内置自然码、小鹤形码，并支持导入首右、墨奇等外部 .txt 码表。开启下方「直接辅助」可在句中连打消歧，也可点候选栏右侧「辅」键按形码筛选（支持全拼、双拼、14 键与合并键布局；不支持九键），可与「Shift 键分词」共存",
            jumps = listOf("Shift 键分词"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.selectableGroup()) {
            options.forEach { opt ->
                val optionId = opt?.id
                val isSelected = selectedId == optionId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("double-pinyin-aux-code:${optionId ?: "off"}")
                        .selectable(isSelected, enabled = !importing, role = Role.RadioButton) {
                            if (isSelected) return@selectable
                            selectAndApply(optionId, opt?.title)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = isSelected, onClick = null, enabled = !importing)
                    Column(Modifier.weight(1f)) {
                        Text(opt?.title ?: "关", style = MaterialTheme.typography.bodyMedium)
                        if (opt != null) {
                            Text(
                                opt.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (opt != null && opt.isCustom) {
                        val customEntry = customEntries.firstOrNull { it.id == opt.id }
                        if (customEntry != null) {
                            IconButton(
                                enabled = !importing,
                                onClick = { pendingDelete = customEntry },
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "删除 ${customEntry.title}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                enabled = !importing,
                onClick = { importLauncher.launch(arrayOf("text/*", "application/octet-stream")) },
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (importing) "导入中…" else "导入自定义辅助码")
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "支持「字<Tab>辅助码」「字=辅助码」纯文本（.txt）或 Rime .dict.yaml，导入时自动清洗非法编码并立即应用。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        applyStatus?.let { status ->
            Spacer(Modifier.height(4.dp))
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        }
        val needsAuxTable = if (selectedId == null) "请先在上方选择或导入辅助码表" else null
        HorizontalDivider()
        SettingsToggleItem(
            icon = Icons.Outlined.Tune,
            title = "双拼直接辅助",
            subtitle = "双拼免按「辅」键，在字音后直接接 1～2 码形码句中连打消歧（26 键、14 键、合并键及导入码表均支持）；关闭后仍可点「辅」键手动筛选",
            checked = keyboardPrefs.doublePinyinDirectAux,
            onCheckedChange = { enabled ->
                KeyboardInputPreferences.update(appContext) { copy(doublePinyinDirectAux = enabled) }
            },
            lockMessage = needsAuxTable,
        )
        HorizontalDivider()
        SettingsToggleItem(
            icon = Icons.Outlined.Tune,
            title = "全拼直接辅助",
            subtitle = "26 键全拼完整音节后直接跟 2 码形码精准选字（内置与导入码表均支持）",
            checked = keyboardPrefs.fullPinyinDirectAux,
            onCheckedChange = { enabled ->
                KeyboardInputPreferences.update(appContext) { copy(fullPinyinDirectAux = enabled) }
            },
            lockMessage = needsAuxTable,
        )
    }
}
