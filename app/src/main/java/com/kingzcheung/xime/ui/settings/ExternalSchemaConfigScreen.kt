package com.kingzcheung.xime.ui.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.twotone.Gesture
import androidx.compose.material.icons.twotone.Keyboard
import androidx.compose.material.icons.twotone.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.glide.ExternalGlideEncodings
import com.kingzcheung.xime.rime.SchemaChangeApplier
import com.kingzcheung.xime.settings.DoublePinyinSchemes
import com.kingzcheung.xime.settings.ExternalSchemaConfigManager
import com.kingzcheung.xime.settings.ImportedSchemaLayoutSupport
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.LayoutKind
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.i18n.UiToast
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.viewmodel.SchemaSettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ExternalSchemaConfigScreen(
    schemaId: String,
    onBack: () -> Unit,
    schemaViewModel: SchemaSettingsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val applying by SchemaChangeApplier.applying.collectAsState()
    val schemaUiState by schemaViewModel.uiState.collectAsState()
    val keyboardPrefs = rememberKeyboardInputPreferences()

    val resolvedSchemaId = remember(schemaId) { ExternalSchemaConfigManager.resolveTargetSchemaId(schemaId) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var model by remember(resolvedSchemaId) { mutableStateOf<ExternalSchemaConfigManager.ExternalSchemaConfigModel?>(null) }
    var loaded by remember(resolvedSchemaId) { mutableStateOf(false) }
    var auditResult by remember(resolvedSchemaId) { mutableStateOf<ImportedSchemaLayoutSupport.AuditResult?>(null) }

    var switchDraft by remember(resolvedSchemaId) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var selectedScheme by remember(resolvedSchemaId) { mutableStateOf<String?>(null) }
    var selectedAuxMode by remember(resolvedSchemaId) { mutableStateOf<String?>(null) }
    var selectedFuzzy by remember(resolvedSchemaId) { mutableStateOf<Set<String>>(emptySet()) }

    var expandSchemePicker by remember { mutableStateOf(false) }
    var expandFuzzyPicker by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showGlideDialog by remember { mutableStateOf(false) }

    LaunchedEffect(resolvedSchemaId, reloadTick) {
        val (loadedModel, loadedAudit) = withContext(Dispatchers.IO) {
            val m = ExternalSchemaConfigManager.inspect(context, resolvedSchemaId)
            val rimeDir = SchemaManager.getRimeDir(context)
            val schemaText = File(rimeDir, "$resolvedSchemaId.schema.yaml").takeIf { it.isFile }
                ?.let { runCatching { it.readText() }.getOrNull() }
            val customText = File(rimeDir, "$resolvedSchemaId.custom.yaml").takeIf { it.isFile }
                ?.let { runCatching { it.readText() }.getOrNull() }
            val audit = schemaText?.let { ImportedSchemaLayoutSupport.audit(resolvedSchemaId, it, customText) }
            m to audit
        }
        model = loadedModel
        auditResult = loadedAudit
        if (loadedModel != null) {
            switchDraft = loadedModel.switches.associate { it.index to it.currentReset }
            selectedScheme = loadedModel.wanxiang?.selectedScheme
            selectedAuxMode = loadedModel.wanxiang?.auxMode
            selectedFuzzy = loadedModel.wanxiang?.enabledFuzzyRules.orEmpty()
        }
        loaded = true
    }

    val currentModel = model
    val wanxiang = currentModel?.wanxiang
    val switchesDirty = currentModel != null && currentModel.switches.any { sw ->
        (switchDraft[sw.index] ?: sw.currentReset) != sw.currentReset
    }
    val wanxiangDirty = wanxiang != null && (
        selectedScheme != wanxiang.selectedScheme ||
            selectedAuxMode != wanxiang.auxMode ||
            selectedFuzzy != wanxiang.enabledFuzzyRules
        )
    val hasChanges = switchesDirty || wanxiangDirty

    val schemaMeta = remember(schemaUiState.allSchemas, resolvedSchemaId) {
        schemaUiState.allSchemas.firstOrNull { it.schemaId == resolvedSchemaId }
    }
    val profile = remember(resolvedSchemaId) { InputProfiles.describe(resolvedSchemaId) }
    val supportsGlide = profile.scheme == InputScheme.EXTERNAL && profile.layout.kind == LayoutKind.ALPHABETIC
    val glideEncodings = remember(context) {
        listOf(ExternalGlideEncodings.PINYIN to "全拼") +
            DoublePinyinSchemes.all(context).filterNot { it.usesSemicolon }.map { it.id to it.name }
    }

    if (showResetDialog && currentModel != null) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("恢复方案默认配置") },
            text = { Text("将移除 ${currentModel.schemaId}.custom.yaml 补丁并重新应用原方案默认设定，确定继续吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        saving = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                ExternalSchemaConfigManager.resetCustomYaml(context, currentModel.schemaId)
                            }
                            saving = false
                            result.onSuccess {
                                reloadTick++
                                UiToast.makeText(context, "已恢复默认配置并开始应用", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                UiToast.makeText(context, err.message ?: "恢复失败", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                ) { Text("恢复默认") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("取消") }
            },
        )
    }

    if (showLanguageDialog && schemaMeta != null) {
        SchemaLanguageDialog(
            schema = schemaMeta,
            onChosen = { lang ->
                showLanguageDialog = false
                schemaViewModel.setSchemaLanguage(schemaMeta.schemaId, lang) {
                    UiToast.makeText(
                        context,
                        if (lang == null) "已改回未标注语言" else "已设为${lang.displayName}",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onDismiss = { showLanguageDialog = false },
        )
    }

    if (showGlideDialog && supportsGlide) {
        var pickingGlide by remember(schemaId) { mutableStateOf(keyboardPrefs.externalGlideEncodings[schemaId]) }
        AlertDialog(
            onDismissRequest = { showGlideDialog = false },
            title = { Text("${currentModel?.displayName ?: schemaId} 滑行编码") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "这个方案的编码按哪种拼音规则来，滑行就按哪种出码。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    GlideRadioRow("不滑行", pickingGlide == null) { pickingGlide = null }
                    glideEncodings.forEach { (encoding, title) ->
                        GlideRadioRow(title, pickingGlide == encoding) { pickingGlide = encoding }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        keyboardPrefs.copy(
                            externalGlideEncodings = ExternalGlideEncodings.with(
                                keyboardPrefs.externalGlideEncodings,
                                schemaId,
                                pickingGlide,
                            ),
                        ).save(context)
                        showGlideDialog = false
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showGlideDialog = false }) { Text("取消") }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = currentModel?.displayName ?: schemaId,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "外部方案配置",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        bottomBar = {
            if (currentModel != null && currentModel.isConfigurable) {
                Surface(
                    tonalElevation = 2.dp,
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        if (applying || saving) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (saving) "正在写入配置…" else "正在后台应用方案更改…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = { showResetDialog = true },
                                enabled = !saving && (currentModel.hasCustomYaml || hasChanges),
                                modifier = Modifier.weight(1f).testTag("external-schema-reset"),
                            ) {
                                Text("恢复默认")
                            }
                            Button(
                                onClick = {
                                    saving = true
                                    scope.launch {
                                        val wxSel = if (wanxiangDirty && wanxiang != null) {
                                            ExternalSchemaConfigManager.WanxiangSelection(
                                                scheme = selectedScheme,
                                                auxMode = selectedAuxMode,
                                                enabledFuzzyRules = selectedFuzzy,
                                            )
                                        } else null
                                        val result = withContext(Dispatchers.IO) {
                                            ExternalSchemaConfigManager.saveAndApply(
                                                context = context,
                                                model = currentModel,
                                                switchResets = switchDraft,
                                                wanxiangSelection = wxSel,
                                            )
                                        }
                                        saving = false
                                        result.onSuccess {
                                            reloadTick++
                                            UiToast.makeText(context, "已保存并开始应用", Toast.LENGTH_SHORT).show()
                                        }.onFailure { err ->
                                            UiToast.makeText(context, err.message ?: "保存失败", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                enabled = !saving && hasChanges,
                                modifier = Modifier.weight(1.4f).testTag("external-schema-save"),
                            ) {
                                Text("保存并应用")
                            }
                        }
                    }
                }
            }
        },
    ) { paddingValues ->
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!loaded) {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            } else if (currentModel == null) {
                SettingsNote("未找到方案文件 $schemaId.schema.yaml，请确认方案是否已安装。")
            } else {
                SettingsNote("修改仅写入 ${currentModel.schemaId}.custom.yaml，不会改动原方案文件。")

                // 区块 1：万象生态自动检测项（编码方案 / 直接与间接辅助 / 模糊音）
                if (wanxiang != null) {
                    SettingsSection(title = "编码与辅助码") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (wanxiang.availableSchemes.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { expandSchemePicker = !expandSchemePicker }
                                        .padding(vertical = 4.dp)
                                        .testTag("external-wx-scheme-row"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("拼音 / 双拼方案", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text(
                                            "自动读取自 wanxiang_algebra.yaml",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                            .border(
                                                0.8.dp,
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                                RoundedCornerShape(999.dp),
                                            )
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = selectedScheme ?: "默认",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                if (expandSchemePicker) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        FlowRow(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            wanxiang.availableSchemes.forEach { schemeName ->
                                                SettingsChoiceChip(
                                                    selected = schemeName == selectedScheme,
                                                    onClick = {
                                                        selectedScheme = schemeName
                                                        expandSchemePicker = false
                                                    },
                                                    label = schemeName,
                                                    modifier = Modifier.testTag("external-wx-scheme:$schemeName"),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (wanxiang.supportsAuxMode) {
                                if (wanxiang.availableSchemes.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("辅助码模式", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        listOf("直接辅助", "间接辅助").forEach { mode ->
                                            val chosen = selectedAuxMode == mode
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { selectedAuxMode = mode }
                                                    .testTag("external-wx-aux:$mode"),
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (chosen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                border = BorderStroke(
                                                    width = if (chosen) 1.2.dp else 0.8.dp,
                                                    color = if (chosen) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.outlineVariant,
                                                ),
                                            ) {
                                                Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                    Text(
                                                        text = mode,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (chosen) MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.onSurface,
                                                    )
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(
                                                        text = if (mode == "直接辅助") "无引导符，双拼后直接接辅码连打"
                                                        else "用 / 引导辅码，句中任意连打",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (wanxiang.availableFuzzyOptions.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { expandFuzzyPicker = !expandFuzzyPicker }
                                        .padding(vertical = 4.dp)
                                        .testTag("external-wx-fuzzy-row"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("模糊音", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text(
                                            if (selectedFuzzy.isEmpty()) "未开启"
                                            else "已选 ${selectedFuzzy.size} 项",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (expandFuzzyPicker) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        FlowRow(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            wanxiang.availableFuzzyOptions.forEach { fuzzy ->
                                                val active = fuzzy.ruleName in selectedFuzzy
                                                SettingsChoiceChip(
                                                    selected = active,
                                                    onClick = {
                                                        selectedFuzzy = if (active) selectedFuzzy - fuzzy.ruleName
                                                        else selectedFuzzy + fuzzy.ruleName
                                                    },
                                                    label = fuzzy.label,
                                                    modifier = Modifier.testTag("external-wx-fuzzy:${fuzzy.ruleName}"),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 区块 2：通用 Rime switches 自动开关
                if (currentModel.switches.isNotEmpty()) {
                    val multiSwitches = currentModel.switches.filter { it.isMultiOption }
                    val binarySwitches = currentModel.switches.filterNot { it.isMultiOption }
                    SettingsSection(title = "方案自带开关") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            multiSwitches.forEachIndexed { idx, sw ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                val currentVal = switchDraft[sw.index] ?: sw.currentReset
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(sw.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        for (optIdx in 0 until sw.stateCount) {
                                            SettingsChoiceChip(
                                                selected = currentVal == optIdx,
                                                onClick = { switchDraft = switchDraft + (sw.index to optIdx) },
                                                label = sw.stateLabel(optIdx),
                                                modifier = Modifier.testTag("external-switch:${sw.index}:$optIdx"),
                                            )
                                        }
                                    }
                                }
                            }

                            if (multiSwitches.isNotEmpty() && binarySwitches.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }

                            binarySwitches.forEachIndexed { idx, sw ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                val currentVal = switchDraft[sw.index] ?: sw.currentReset
                                val checked = currentVal == 1
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(sw.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text(
                                            text = "当前：${sw.stateLabel(currentVal)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = checked,
                                        onCheckedChange = { on ->
                                            switchDraft = switchDraft + (sw.index to if (on) 1 else 0)
                                        },
                                        colors = settingsSwitchColors(),
                                        modifier = Modifier.testTag("external-switch:${sw.index}"),
                                    )
                                }
                            }
                        }
                    }
                }

                // 区块 3：键盘联动（语言、滑行编码、合并键支持体检）
                SettingsSection(title = "键盘联动") {
                    if (schemaMeta != null && schemaMeta.languageAssignable) {
                        val langLabel = if (schemaMeta.languageChosen || schemaMeta.language != InputLanguage.UNSPECIFIED) {
                            schemaMeta.language.displayName
                        } else {
                            "${schemaMeta.language.displayName}(自动)"
                        }
                        SettingsItem(
                            icon = Icons.TwoTone.Translate,
                            title = "方案语言",
                            subtitle = "决定字母布局、语音与手写跟随哪种语言",
                            status = langLabel,
                            showArrow = true,
                            onClick = { showLanguageDialog = true },
                        )
                    }
                    if (supportsGlide) {
                        if (schemaMeta != null && schemaMeta.languageAssignable) HorizontalDivider()
                        val curGlide = keyboardPrefs.externalGlideEncodings[schemaId]
                        val glideLabel = curGlide?.let { enc -> glideEncodings.firstOrNull { it.first == enc }?.second } ?: "不滑行"
                        SettingsItem(
                            icon = Icons.TwoTone.Gesture,
                            title = "滑行出码规则",
                            subtitle = if (keyboardPrefs.chineseGlideTyping) "滑行时按所选编码出码" else "需先开启中文滑行输入",
                            status = glideLabel,
                            showArrow = true,
                            onClick = { showGlideDialog = true },
                        )
                    }
                    auditResult?.let { audit ->
                        if (supportsGlide || (schemaMeta != null && schemaMeta.languageAssignable)) HorizontalDivider()
                        SettingsItem(
                            icon = Icons.TwoTone.Keyboard,
                            title = "自定义合并键布局支持",
                            subtitle = if (audit.safeForMerged) "通过安全体检，可在主键盘自定义布局中绑定合并键"
                            else audit.blockReason ?: "仅支持无合并键 26 键布局",
                            status = if (audit.safeForMerged) "支持" else "仅26键",
                            onClick = {},
                        )
                    }
                }

                if (!currentModel.isConfigurable) {
                    SettingsNote("该方案未声明可视化开关或万象转写规则；如需深度定制可在「Rime 配置文件(高级)」中编辑。")
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun GlideRadioRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}
