package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.twotone.Abc
import androidx.compose.material.icons.twotone.Inventory
import androidx.compose.material.icons.twotone.Translate
import androidx.compose.material.icons.twotone.Tune
import androidx.compose.material.icons.twotone.ViewModule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.menubar.dragOrderItem
import com.kingzcheung.xime.ui.menubar.rememberDragOrder
import com.kingzcheung.xime.ui.theme.MaterialLevel
import com.kingzcheung.xime.ui.theme.VisualStyles
import com.kingzcheung.xime.ui.theme.visualMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSettingsContent(
    onOpenSchemaResources: () -> Unit = {},
    onOpenDoublePinyin: () -> Unit = {},
    onOpenChineseInput: () -> Unit = {},
    onOpenEnglishInput: () -> Unit = {},
    onConfigureExternalSchema: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var languages by remember { mutableStateOf(LanguagePreferences.enabled(context)) }
    var orderedLanguages by remember { mutableStateOf(InputModes.languageOrder(context)) }
    var saving by remember { mutableStateOf(false) }
    var expandedLanguageId by rememberSaveable { mutableStateOf<String?>(null) }
    val expandedLanguage = expandedLanguageId?.let { InputLanguage.fromId(it) }
    var autoExpandedOnce by rememberSaveable { mutableStateOf(false) }
    var showManageLanguagesDialog by rememberSaveable { mutableStateOf(false) }
    var showUnlabeledDialog by rememberSaveable { mutableStateOf(false) }
    var managingLanguageId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingEnableSchema by remember { mutableStateOf<SchemaInfo?>(null) }
    var lastSaved by remember { mutableStateOf<Pair<InputLanguage, String>?>(null) }
    val profilesModel: com.kingzcheung.xime.viewmodel.SchemaSettingsViewModel =
        androidx.lifecycle.viewmodel.compose.viewModel()
    val profilesState by profilesModel.uiState.collectAsState()
    var remembered by remember { mutableStateOf(InputModes.rememberedModes(context)) }
    val installedIds = profilesState.allSchemas.mapTo(HashSet()) { it.schemaId }
    val toggleableMeta = profilesState.allSchemas.filter {
        CyimeInputDefaults.hasIndependentToggle(it.schemaId, installedIds)
    }
    val allOrderedProfiles = InputModes.ordered(
        context,
        toggleableMeta.map { it.toSchemaInfo() },
    )
    val enabledSet = profilesState.enabledSchemas.toSet()
    val availableProfiles = InputModes.ordered(
        context,
        profilesState.allSchemas.filter { it.schemaId in enabledSet }.map { it.toSchemaInfo() },
    )
    val disabledInlineProfiles = allOrderedProfiles.filter {
        it.schemaId !in enabledSet && it.schemaId != InputModes.ENGLISH &&
            it.schemaId in CyimeInputDefaults.listedWhenOff
    }
    val currentExternalTargetId = ExternalSchemaConfigManager.resolveTargetSchemaId(profilesState.currentSchema)
    var externalConfigTick by remember { mutableIntStateOf(0) }
    val configurableExternalSchemas by produceState<List<ExternalSchemaConfigManager.ExternalSchemaSummary>>(
        emptyList(),
        profilesState.currentSchema,
        profilesState.allSchemas,
        externalConfigTick,
    ) {
        value = withContext(Dispatchers.IO) {
            val all = ExternalSchemaConfigManager.listConfigurableExternalSchemas(
                context = context,
                candidateSchemaIds = profilesState.allSchemas.map { it.schemaId },
            )
            all.sortedByDescending { it.schemaId == currentExternalTargetId }
        }
    }
    val dragOrder = rememberDragOrder(orderedLanguages.map { it.id }) { ids ->
        InputModes.saveLanguageOrder(context, ids)
        orderedLanguages = InputModes.languageOrder(context)
    }
    val searchRequest = SettingsSearchFocus.request
    LaunchedEffect(searchRequest) {
        val keys = searchRequest?.keys ?: return@LaunchedEffect
        when {
            keys.any { it == "中文输入" || it == "双拼方案" || it == "外部方案配置" } ->
                expandedLanguageId = InputLanguage.CHINESE.id
            "英文输入" in keys ->
                expandedLanguageId = InputLanguage.ENGLISH.id
        }
    }
    LaunchedEffect(availableProfiles, orderedLanguages, profilesState.currentSchema) {
        if (!autoExpandedOnce && searchRequest == null && orderedLanguages.isNotEmpty() && availableProfiles.isNotEmpty()) {
            val activeLang = InputModes.languageOf(profilesState.currentSchema, availableProfiles)
            expandedLanguageId = (activeLang.takeIf { it in languages } ?: orderedLanguages.firstOrNull())?.id
            autoExpandedOnce = true
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        languages = LanguagePreferences.enabled(context)
        orderedLanguages = InputModes.languageOrder(context)
        profilesModel.refresh()
        remembered = InputModes.rememberedModes(context)
        externalConfigTick++
    }

    val installedSchemaIds = profilesState.allSchemas.mapTo(HashSet()) { it.schemaId }
    val installedLanguages = profilesState.allSchemas.mapTo(HashSet()) { it.language }
    val allRows = languageRows(
        dragOrder.order + orderedLanguages.map { it.id },
        languages,
        installedSchemaIds,
        installedLanguages = installedLanguages,
    )
    // 「已启用语言」仅展示真正在用且已启用的语言（英文始终保留，不展示点不动的假开关）。
    val enabledIds = allRows.filter { id ->
        val lang = InputLanguage.fromId(id) ?: return@filter false
        lang == InputLanguage.ENGLISH || lang in languages
    }
    val disabledNames = allRows.mapNotNull { id ->
        val lang = InputLanguage.fromId(id) ?: return@mapNotNull null
        lang.displayName.takeIf { lang != InputLanguage.ENGLISH && lang !in languages }
    }
    val unlabeled = profilesState.allSchemas.filter { it.languageAssignable }

    KeyboardSettingsScaffold(
        "语言与方案",
        onBack,
        preview = true,
        modifier = Modifier.testTag("language-settings"),
    ) { modifier ->
        SettingsSearchAutoScroll(dragOrder.list)
        LazyColumn(
            modifier = modifier
                .settingsGutterScroll(dragOrder.list)
                .testTag("language-settings-list")
                .padding(horizontal = 16.dp, vertical = 8.dp),
            state = dragOrder.list,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = keyboardPreviewContentPadding(),
        ) {
            item(key = "deploy-banner") { DeploymentStatusBanner() }
            item(key = "enabled-header") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "已启用语言",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    if (enabledIds.size > 1) {
                        Text(
                            "长按卡片排序",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(enabledIds, key = { it }) { id ->
                val language = InputLanguage.entries.first { it.id == id }
                val selected = InputProfileSelection.preferred(
                    availableProfiles,
                    language,
                    remembered[language],
                    profilesState.currentSchema,
                )
                val expanded = expandedLanguage == language
                val summary = when {
                    selected != null -> selected.selectionLabel +
                        if (language == InputLanguage.ENGLISH) "（始终启用）" else ""
                    language !in installedLanguages && language != InputLanguage.ENGLISH -> "未安装该语言方案，请先导入方案"
                    else -> "正在准备可用组合"
                }
                Surface(
                    modifier = Modifier.fillMaxWidth()
                        .testTag("language-drag:${language.id}")
                        .then(dragOrderItem(dragOrder, id, enabledIds.size > 1 && !saving)),
                    shape = RoundedCornerShape(12.dp),
                    border = if (dragOrder.dragging == id) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                    color = if (dragOrder.dragging == id) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        Modifier.fillMaxWidth()
                            .testTag("language-${language.id}")
                            .visualMaterial(VisualStyles.current, 12.dp, level = MaterialLevel.RAISED),
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 68.dp)
                                .clickable { expandedLanguageId = if (expanded) null else language.id }
                                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(36.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.DragHandle,
                                    contentDescription = "拖动排序${language.displayName}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(Modifier.weight(1f).padding(start = 4.dp, end = 8.dp)) {
                                Text(language.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { expandedLanguageId = if (expanded) null else language.id },
                                modifier = Modifier.testTag("language-expand:${language.id}"),
                            ) {
                                Icon(
                                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    if (expanded) "收起${language.displayName}设置" else "展开${language.displayName}设置",
                                )
                            }
                        }
                        if (expanded) {
                            HorizontalDivider(
                                Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            )
                            Spacer(Modifier.height(12.dp))
                            if (selected != null) {
                                fun applySelection(entry: SchemaInfo, rememberLayout: Boolean, layoutId: String? = null) {
                                    InputModes.selectProfile(
                                        context,
                                        entry,
                                        rememberLayout = rememberLayout,
                                        layoutId = layoutId ?: entry.profile.layout.id,
                                    )
                                    remembered = remembered + (language to entry.schemaId)
                                    val current = SettingsPreferences.getCurrentSchema(context)
                                    val active = current.isNotBlank() &&
                                        !com.kingzcheung.xime.ui.keyboard.isHandwritingSchema(current) &&
                                        InputModes.languageOf(current, availableProfiles) == language
                                    val feedback = if (entry.schemaId == InputModes.ENGLISH) {
                                        "已保存：${entry.selectionLabel}，下次切到英文时使用"
                                    } else {
                                        if (active) {
                                            SettingsPreferences.setCurrentSchema(context, entry.schemaId, language)
                                            ImeSchemaRequests.pick(entry.schemaId)
                                        }
                                        profilesModel.refresh()
                                        "已保存：${entry.selectionLabel}，" +
                                            if (active) "键盘已切换" else "下次切到该语言时使用"
                                    }
                                    lastSaved = language to feedback
                                }
                                InputProfileSelectors(
                                    entries = availableProfiles,
                                    selected = selected,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    onManage = null,
                                    onSwitchLayout = { entry, layoutId ->
                                        applySelection(entry, rememberLayout = false, layoutId = layoutId)
                                    },
                                    disabledEntries = disabledInlineProfiles,
                                    onEnableDisabled = { entry -> pendingEnableSchema = entry },
                                    onSelect = { entry ->
                                        applySelection(entry, rememberLayout = true)
                                    },
                                )
                                lastSaved?.takeIf { it.first == language }?.let { (_, text) ->
                                    Text(
                                        text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                            .testTag("language-saved-hint:${language.id}"),
                                    )
                                }
                            }
                            val langToggleable = allOrderedProfiles.filter { it.profile.language == language }
                            if (langToggleable.isNotEmpty()) {
                                val langEnabledCount = langToggleable.count { it.schemaId == InputModes.ENGLISH || it.schemaId in enabledSet }
                                HorizontalDivider(
                                    Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                                SettingsItem(
                                    Icons.TwoTone.Tune,
                                    "管理${language.displayName}布局与方案",
                                    "已启用 $langEnabledCount / ${langToggleable.size} 项，开关实时自动应用",
                                    onClick = { managingLanguageId = language.id },
                                    showArrow = true,
                                    searchKey = "管理${language.displayName}布局与方案",
                                )
                            }
                            if (language == InputLanguage.CHINESE) {
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                SettingsItem(
                                    Icons.TwoTone.Translate,
                                    "中文输入",
                                    "繁体、生僻字、拼音纠错、模糊音",
                                    onClick = onOpenChineseInput,
                                    showArrow = true,
                                    searchKey = "中文输入",
                                )
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                SettingsItem(
                                    Icons.TwoTone.ViewModule,
                                    "双拼方案",
                                    "选择双拼方案，或自建与辅助码",
                                    onClick = onOpenDoublePinyin,
                                    showArrow = true,
                                    searchKey = "双拼方案",
                                )
                                configurableExternalSchemas.forEachIndexed { idx, ext ->
                                    val isActive = ext.schemaId == currentExternalTargetId
                                    val title = if (isActive) "当前方案配置" else "${ext.displayName} 配置"
                                    val subtitle = if (ext.supportsAuxMode) {
                                        "调整「${ext.displayName}」的直接 / 间接辅助码、编码与自带开关"
                                    } else {
                                        "调整「${ext.displayName}」的编码与自带开关"
                                    }
                                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                    SettingsItem(
                                        Icons.TwoTone.Tune,
                                        title,
                                        subtitle,
                                        onClick = { onConfigureExternalSchema(ext.schemaId) },
                                        showArrow = true,
                                        status = ext.auxMode ?: if (isActive) "当前使用" else null,
                                        searchKey = if (idx == 0) "外部方案配置" else title,
                                    )
                                }
                            } else if (language == InputLanguage.ENGLISH) {
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                SettingsItem(
                                    Icons.TwoTone.Abc,
                                    "英文输入",
                                    "自动切英文、自动加空格、邮箱后缀",
                                    onClick = onOpenEnglishInput,
                                    showArrow = true,
                                    searchKey = "英文输入",
                                )
                            } else {
                                LetterLanguage.of(language)?.let {
                                    WordListStatus(it, Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
            item(key = "manage-languages") {
                val manageSubtitle = when {
                    disabledNames.isNotEmpty() ->
                        "未启用：${disabledNames.take(4).joinToString("、")}${if (disabledNames.size > 4) "等" else ""}"
                    else -> "管理已安装语言的启停"
                }
                OutlinedButton(
                    onClick = { showManageLanguagesDialog = true },
                    modifier = Modifier.fillMaxWidth().testTag("language-more"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("添加或停用语言", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            manageSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item(key = "schema-management") {
                Spacer(Modifier.height(4.dp))
                SettingsSection(title = "方案管理") {
                    SettingsItem(
                        Icons.TwoTone.Inventory,
                        "已安装的方案",
                        "跨语言排序、导入与卸载方案包、查看部署状态",
                        onClick = onOpenSchemaResources,
                        showArrow = true,
                        searchKey = "已安装的方案",
                    )
                    if (unlabeled.isNotEmpty()) {
                        HorizontalDivider()
                        SettingsItem(
                            Icons.TwoTone.Translate,
                            "待指定语言",
                            "有 ${unlabeled.size} 个导入方案未标注语言，点开设置",
                            onClick = { showUnlabeledDialog = true },
                            showArrow = true,
                            status = "${unlabeled.size} 项",
                            searchKey = "导入方案的语言:${unlabeled.first().schemaId}",
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    pendingEnableSchema?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingEnableSchema = null },
            title = { Text("启用「${target.selectionLabel}」？") },
            text = {
                val extraNote = if (target.schemaId == "pinyin_14jian") {
                    "\n\n启用后，已开启的双拼方案（如首道、小鹤）也会自动生成 14 键版本。"
                } else ""
                Text("启用后将自动应用并出现在「${target.profile.language.displayName}」的布局/方案列表中。$extraNote")
            },
            confirmButton = {
                TextButton(onClick = {
                    val meta = profilesState.allSchemas.firstOrNull { it.schemaId == target.schemaId }
                    if (meta != null && meta.schemaId !in enabledSet) {
                        profilesModel.toggleSchema(meta)
                        lastSaved = target.profile.language to "已启用「${target.selectionLabel}」，正在自动应用"
                    }
                    pendingEnableSchema = null
                }) { Text("启用") }
            },
            dismissButton = {
                TextButton(onClick = { pendingEnableSchema = null }) { Text("取消") }
            },
        )
    }

    managingLanguageId?.let { langId ->
        val language = InputLanguage.fromId(langId)
        if (language != null) {
            val grouped = allOrderedProfiles
                .filter { it.profile.language == language }
                .groupBy { it.profile.layout.displayName }
            AlertDialog(
                onDismissRequest = { managingLanguageId = null },
                title = { Text("管理${language.displayName}布局与方案") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            "开关变更后自动应用。关闭某布局会影响依赖它的双拼变体（如关闭 14键）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        grouped.entries.forEachIndexed { gIdx, (layoutName, groupItems) ->
                            if (gIdx > 0) Spacer(Modifier.height(10.dp))
                            Text(
                                layoutName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                            groupItems.forEachIndexed { idx, info ->
                                val isDirectEnglish = info.schemaId == InputModes.ENGLISH
                                val checked = isDirectEnglish || info.schemaId in enabledSet
                                val meta = profilesState.allSchemas.firstOrNull { it.schemaId == info.schemaId }
                                val problem = profilesState.schemaProblems[info.schemaId]
                                if (idx > 0) HorizontalDivider()
                                Row(
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .toggleable(checked, enabled = !isDirectEnglish && meta != null, role = Role.Switch) {
                                            if (!isDirectEnglish && meta != null) {
                                                profilesModel.toggleSchema(meta)
                                            }
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(info.schemeLabel, style = MaterialTheme.typography.bodyLarge)
                                        val sub = when {
                                            isDirectEnglish -> "内置英文模式，始终启用"
                                            problem != null -> problem
                                            else -> info.resourceLabel
                                        }
                                        Text(
                                            sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (problem != null) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (isDirectEnglish) {
                                        Text(
                                            "始终启用",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        Switch(
                                            checked = checked,
                                            onCheckedChange = null,
                                            colors = settingsSwitchColors(),
                                            modifier = Modifier.testTag("language-schema-toggle:${info.schemaId}"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { managingLanguageId = null }) { Text("完成") }
                },
            )
        }
    }

    if (showManageLanguagesDialog) {
        AlertDialog(
            onDismissRequest = { if (!saving) showManageLanguagesDialog = false },
            title = { Text("添加或停用语言") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    allRows.forEachIndexed { idx, id ->
                        val language = InputLanguage.entries.first { it.id == id }
                        val checked = language == InputLanguage.ENGLISH || language in languages
                        val canChange = language != InputLanguage.ENGLISH && !saving
                        if (idx > 0) HorizontalDivider()
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .toggleable(checked, enabled = canChange, role = Role.Switch) { enabled ->
                                    scope.launch {
                                        saving = true
                                        try {
                                            withContext(Dispatchers.IO) {
                                                LanguagePreferences.save(context, language, enabled)
                                            }
                                            languages = LanguagePreferences.enabled(context)
                                            orderedLanguages = InputModes.languageOrder(context)
                                            profilesModel.refresh()
                                            if (enabled) expandedLanguageId = language.id
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                            throw cancelled
                                        } finally {
                                            saving = false
                                        }
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(language.displayName, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            if (language == InputLanguage.ENGLISH) {
                                Text(
                                    "始终启用",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Switch(
                                    checked = checked,
                                    onCheckedChange = null,
                                    enabled = canChange,
                                    colors = settingsSwitchColors(),
                                    modifier = Modifier.testTag("language-toggle:${language.id}"),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = { showManageLanguagesDialog = false }) { Text("完成") }
            },
        )
    }

    if (showUnlabeledDialog && unlabeled.isNotEmpty()) {
        var picking by remember { mutableStateOf<SchemaMeta?>(null) }
        if (picking == null) {
            AlertDialog(
                onDismissRequest = { showUnlabeledDialog = false },
                title = { Text("待指定语言") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        unlabeled.forEachIndexed { idx, schema ->
                            if (idx > 0) HorizontalDivider()
                            SettingsItem(
                                Icons.TwoTone.Translate,
                                schema.name,
                                "方案没写语言，点开选一次",
                                onClick = { picking = schema },
                                showArrow = true,
                                status = if (schema.languageChosen || schema.language == InputLanguage.UNSPECIFIED) {
                                    schema.language.displayName
                                } else {
                                    "${schema.language.displayName}(自动)"
                                },
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showUnlabeledDialog = false }) { Text("关闭") }
                },
            )
        } else {
            val target = picking!!
            SchemaLanguageDialog(
                target,
                onChosen = { language ->
                    picking = null
                    profilesModel.setSchemaLanguage(target.schemaId, language) {
                        languages = LanguagePreferences.enabled(context)
                        orderedLanguages = InputModes.languageOrder(context)
                        lastSaved = (language ?: InputLanguage.CHINESE) to (
                            if (language == null) "已改回未标注语言"
                            else "已设为${language.displayName}，切到这个方案时生效"
                        )
                    }
                },
                onDismiss = { picking = null },
            )
        }
    }
}

internal const val MORE_LANGUAGES_ROW = "more-languages"

/** 收进「更多语言」的：没开启的字母类语言（西、德、法、意、俄、韩语）。开着的、中文、日语照常列出。 */
internal fun foldedLanguages(rows: List<String>, enabled: Set<InputLanguage>): List<String> =
    rows.filter { id -> enabled.none { it.id == id } && InputLanguage.fromId(id)?.let { LetterLanguage.of(it) } != null }

/** 实际列出的行：收起时只到「更多语言」那一行，展开时它下面接着列这些语言。 */
internal fun languageListRows(rows: List<String>, enabled: Set<InputLanguage>, moreOpen: Boolean): List<String> {
    val folded = foldedLanguages(rows, enabled)
    if (folded.isEmpty()) return rows
    return rows.filterNot { it in folded } + MORE_LANGUAGES_ROW + (if (moreOpen) folded else emptyList())
}

/**
 * 语言卡片的顺序：启用的按拖动顺序，后面是没启用的；每种语言只出现一次（LazyColumn 的 key 不能重复）。
 * [installedSchemas] 非空时，未导入方案文件的小语种（[LetterLanguage]）不列出，保持界面精简，导入对应方案包后立即出现。
 */
internal fun languageRows(
    enabledOrder: List<String>,
    enabled: Set<InputLanguage>,
    installedSchemas: Set<String>? = null,
    installedLanguages: Set<InputLanguage>? = null,
): List<String> {
    fun visible(id: String): Boolean {
        if (installedSchemas == null) return true
        val lang = InputLanguage.fromId(id) ?: return false
        if (lang == InputLanguage.JAPANESE) return JapaneseSchemas.ids.any { it in installedSchemas }
        if (lang == InputLanguage.CANTONESE && installedLanguages != null) {
            return lang in installedLanguages || lang in enabled
        }
        val letter = LetterLanguage.of(lang) ?: return true
        return letter.schemaId in installedSchemas
    }
    val head = enabledOrder.distinct().filter { id -> enabled.any { it.id == id } && visible(id) }
    return head + InputLanguage.supported.map { it.id }.filter { it !in head && visible(it) }
}
