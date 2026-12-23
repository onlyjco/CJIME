package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.viewmodel.CustomPhraseUiState
import com.kingzcheung.xime.viewmodel.CustomPhraseViewModel
import com.kingzcheung.xime.viewmodel.MAX_PHRASE_PLACE
import com.kingzcheung.xime.viewmodel.phrasePlace

/**
 * 词库：我的短语（打编码出固定短语）、导入词库（下载/导入、开关、删除）、删掉的候选（旧版本藏起来的词）、
 * 查词（一个词在内置词库、导入词库、我的短语里有没有，编码是什么）。四个标签同一种排法：顶部一个输入框，
 * 下面一行一条，连成和其他设置页一样的卡片（SettingsGroupRow），不放说明段落。短语对所有键盘通用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionarySettingsContent(
    onBack: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onCellDictionaries: () -> Unit = {},
    onContribute: () -> Unit = {},
) {
    val dictTabs = listOf("我的短语", "英文词库", "导入词库", "删掉的候选", "查词")
    var selectedDictTab by remember { mutableIntStateOf(0) }
    var enAddRequestSignal by remember { mutableIntStateOf(0) }
    val searchRequest = SettingsSearchFocus.request
    LaunchedEffect(searchRequest) {
        val keys = searchRequest?.keys ?: return@LaunchedEffect
        val tabIndex = dictTabs.indexOfFirst { it in keys }
        if (tabIndex >= 0) selectedDictTab = tabIndex
    }
    val customPhraseVM: CustomPhraseViewModel = viewModel(key = "dict_custom_phrase")
    val customPhraseState by customPhraseVM.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { customPhraseVM.loadShared() }
    // 页面整体让到键盘上方：键盘开着时右下角「+」也点得到（11-03 平板复现：键盘盖住了添加按钮）。
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text("词库", modifier = Modifier.settingsSearchTitleAnchor("词库")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        floatingActionButton = {
            if (selectedDictTab == 0 || selectedDictTab == 1) {
                FloatingActionButton(
                    onClick = {
                        if (selectedDictTab == 0) customPhraseVM.showAddDialog()
                        else enAddRequestSignal++
                    },
                    containerColor = MaterialTheme.colorScheme.primary
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = if (selectedDictTab == 0) "添加短语" else "添加英文词",
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedDictTab,
                edgePadding = 8.dp,
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                dictTabs.forEachIndexed { index, title ->
                    Tab(selected = selectedDictTab == index, onClick = { selectedDictTab = index }) {
                        Box(Modifier.height(48.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                            Text(
                                title,
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.settingsSearchTitleAnchor(title),
                            )
                        }
                    }
                }
            }
            when (selectedDictTab) {
                1 -> EnglishWordMemoryPanel(addRequestSignal = enAddRequestSignal)
                2 -> CellDictionarySettingsContent(onBack = onBack, embedded = true)
                3 -> T9SuppressionPanel()
                4 -> DictionaryLookupPanel()
                else -> CustomPhraseTabContent(viewModel = customPhraseVM, uiState = customPhraseState)
            }
        }
    }
}

/** The search box every tab starts with. */
@Composable
internal fun DictionarySearchField(value: String, onValueChange: (String) -> Unit, placeholder: String,
                                   modifier: Modifier = Modifier) {
    // 进页面不抢焦点、不弹键盘：手指按到搜索框才允许它拿焦点（11-03：从键盘菜单进词库时搜索框自己弹出键盘）。
    var touched by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder) },
        singleLine = true,
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "清除搜索")
                }
            }
        } else null,
        modifier = modifier
            .pointerInput(Unit) {
                awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); touched = true }
            }
            .focusProperties { canFocus = touched },
    )
}

/** A tab with nothing to list: one plain line in the middle. */
@Composable
internal fun DictionaryEmptyLine(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 导入短语那里的说明：文件每行几列、认哪些别的格式。 */
private const val PHRASE_FILE_FORMAT = "每行：短语 Tab 编码 Tab 排序 Tab 固定在第几位，后两列可不填" +
    "（只填固定位置时排序留空）。也认 Gboard 导出的个人词库、搜狗和 QQ 拼音的短语（编码,位置=短语）"

@Composable
private fun CustomPhraseTabContent(
    viewModel: CustomPhraseViewModel,
    uiState: CustomPhraseUiState,
) {
    val listState = rememberLazyListState()
    var selectionMode by remember { mutableStateOf(false) }
    var selectedEntries by remember { mutableStateOf<Set<com.kingzcheung.xime.settings.DictEntry>>(emptySet()) }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.entries) {
        if (selectedEntries.isNotEmpty()) {
            val existing = uiState.entries.toSet()
            selectedEntries = selectedEntries.filter { it in existing }.toSet()
        }
        if (uiState.entries.isEmpty()) selectionMode = false
    }
    val filteredWithIndices = remember(uiState.entries, uiState.filteredEntries) {
        val indexByEntry = java.util.IdentityHashMap<com.kingzcheung.xime.settings.DictEntry, Int>(uiState.entries.size)
        uiState.entries.forEachIndexed { idx, item -> indexByEntry[item] = idx }
        uiState.filteredEntries.mapNotNull { entry ->
            val idx = indexByEntry[entry] ?: uiState.entries.indexOf(entry).takeIf { it >= 0 }
            idx?.let { it to entry }
        }
    }
    // 从文件导入短语（#298）：每行「短语 Tab 编码 Tab 排序 Tab 固定在第几位」的文本，Gboard 个人词库，搜狗/QQ 短语。
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::importPhrases) }
    // 导出我的短语：和导入同一种格式，再导入原样还原（排序、固定位置都在）。
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")) { uri -> uri?.let(viewModel::exportPhrases) }
    Column(Modifier.fillMaxSize()) {
        DictionarySearchField(
            uiState.searchQuery,
            viewModel::setSearchQuery,
            "搜索短语或编码",
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(state = listState, modifier = Modifier.settingsGutterScroll(listState).weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp)) {
            item(key = "phrase_import") {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selectionMode) {
                        val filteredEntrySet = filteredWithIndices.map { it.second }.toSet()
                        val allFilteredSelected = filteredEntrySet.isNotEmpty() && filteredEntrySet.all { it in selectedEntries }
                        TextButton(
                            onClick = {
                                selectedEntries = if (allFilteredSelected) {
                                    selectedEntries - filteredEntrySet
                                } else {
                                    selectedEntries + filteredEntrySet
                                }
                            },
                            enabled = filteredEntrySet.isNotEmpty(),
                        ) { Text(if (allFilteredSelected) "取消全选" else "全选当前") }
                        TextButton(
                            onClick = { confirmBatchDelete = true },
                            enabled = selectedEntries.isNotEmpty(),
                        ) {
                            Text(
                                "删除所选(${selectedEntries.size})",
                                color = if (selectedEntries.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = {
                            selectionMode = false
                            selectedEntries = emptySet()
                        }) { Text("完成") }
                    } else {
                        TextButton(onClick = { importLauncher.launch(arrayOf("text/*")) },
                            modifier = Modifier.testTag("phrase-import")) { Text("从文件导入短语") }
                        if (uiState.entries.isNotEmpty()) {
                            TextButton(onClick = { exportLauncher.launch("我的短语.txt") },
                                modifier = Modifier.testTag("phrase-export")) { Text("导出") }
                            TextButton(
                                onClick = {
                                    selectionMode = true
                                    selectedEntries = emptySet()
                                },
                                modifier = Modifier.testTag("phrase-batch-delete"),
                            ) { Text("批量删除") }
                        }
                    }
                }
                Text(uiState.importMessage ?: PHRASE_FILE_FORMAT,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            uiState.isLoading -> item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            uiState.entries.isEmpty() -> item { DictionaryEmptyLine("还没有短语，点 + 添加") }
            uiState.filteredEntries.isEmpty() -> item { DictionaryEmptyLine("没有找到") }
            else -> itemsIndexed(filteredWithIndices, key = { _, (idx, _) -> "cp_$idx" }) { row, (index, entry) ->
                val checked = entry in selectedEntries
                SettingsGroupRow(row, filteredWithIndices.size) {
                    val shownWord = com.kingzcheung.xime.settings.PhraseLineBreaks.shown(entry.word)
                    SettingsListRow(shownWord, entry.code,
                        Modifier.clickable {
                            if (selectionMode) {
                                selectedEntries = if (checked) selectedEntries - entry else selectedEntries + entry
                            } else {
                                viewModel.setEditing(index, entry); viewModel.showEditDialog()
                            }
                        }) {
                        if (selectionMode) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedEntries = if (isChecked) selectedEntries + entry else selectedEntries - entry
                                },
                            )
                        } else {
                            IconButton(onClick = { viewModel.deleteEntry(index) }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除$shownWord",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        // 固定的词：长按候选「固定」「固定在第 N 位」的，和短语填了第几位的。同短语同位置在不同键位展开出的编码合并一行。
        val pins = uiState.pinGroups.filter { pin ->
            uiState.searchQuery.isEmpty() || pin.word.contains(uiState.searchQuery) ||
                pin.codes.any { it.contains(uiState.searchQuery, ignoreCase = true) }
        }
        if (!uiState.isLoading && pins.isNotEmpty()) {
            item(key = "pins_title") { SettingsGroupTitle("固定的词", Modifier.padding(top = 12.dp)) }
            itemsIndexed(pins, key = { _, pin -> "pin_${pin.place}_${pin.codes.joinToString(",")}_${pin.word}" }) { row, pin ->
                SettingsGroupRow(row, pins.size) {
                    SettingsListRow(com.kingzcheung.xime.settings.PhraseLineBreaks.shown(pin.word),
                        "编码 ${pin.displayCode} - " + if (pin.place == 0) "排第一" else "第 ${pin.place} 位") {
                        TextButton(onClick = { viewModel.unpinGroup(pin) }) { Text("取消固定") }
                    }
                }
            }
        }
        }
    }

    if (confirmBatchDelete) {
        val targets = selectedEntries.toList()
        AlertDialog(
            onDismissRequest = { confirmBatchDelete = false },
            title = { Text("确认删除所选短语？") },
            text = { Text("将删除选中的 ${targets.size} 条自定义短语及其固定位置设置，此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmBatchDelete = false
                    selectionMode = false
                    selectedEntries = emptySet()
                    viewModel.deleteEntries(targets)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchDelete = false }) { Text("取消") }
            },
        )
    }

    if (uiState.showAddDialog) {
        PhraseEditDialog(
            title = "添加短语",
            word = uiState.editWord,
            code = uiState.editCode,
            weight = uiState.editWeight,
            place = uiState.editPlace,
            onWordChange = viewModel::setEditWord,
            onCodeChange = viewModel::setEditCode,
            onWeightChange = viewModel::setEditWeight,
            onPlaceChange = viewModel::setEditPlace,
            onConfirm = { viewModel.addEntry(uiState.editWord, uiState.editCode, uiState.editWeight.toIntOrNull(),
                phrasePlace(uiState.editPlace)); viewModel.hideAddDialog() },
            onDismiss = viewModel::hideAddDialog,
        )
    }
    if (uiState.showEditDialog) {
        PhraseEditDialog(
            title = "编辑短语",
            word = uiState.editWord,
            code = uiState.editCode,
            weight = uiState.editWeight,
            place = uiState.editPlace,
            onWordChange = viewModel::setEditWord,
            onCodeChange = viewModel::setEditCode,
            onWeightChange = viewModel::setEditWeight,
            onPlaceChange = viewModel::setEditPlace,
            onConfirm = { viewModel.updateEntry(uiState.editIndex, uiState.editWord, uiState.editCode,
                uiState.editWeight.toIntOrNull(), phrasePlace(uiState.editPlace)); viewModel.hideEditDialog() },
            onDismiss = viewModel::hideEditDialog,
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PhraseEditDialog(
    title: String,
    word: String,
    code: String,
    weight: String,
    place: String,
    onWordChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onWeightChange: (String) -> Unit,
    onPlaceChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            // 短语可以多行（发票抬头、地址）：回车换行，粘贴多行原样保留。
            OutlinedTextField(value = word, onValueChange = onWordChange,
                label = { Text("短语") }, maxLines = 6, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = code, onValueChange = onCodeChange,
                label = { Text("编码，例如 dz") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = weight, onValueChange = onWeightChange,
                label = { Text("排序(可不填，数字大的在前)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            // 搜狗「zm,1=」那样指定第几位：锁在这个位置，别的词照常学习；各键盘按自己打出的编码固定。
            OutlinedTextField(value = place, onValueChange = onPlaceChange,
                label = { Text("固定在第几位(可不填，1–$MAX_PHRASE_PLACE)") }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                modifier = Modifier.fillMaxWidth())
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onConfirm, enabled = word.isNotBlank() && code.isNotBlank()) { Text("保存") }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
