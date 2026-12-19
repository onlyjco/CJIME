package com.kingzcheung.xime.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.EnglishCandidatePins
import com.kingzcheung.xime.settings.EnglishWordMemory
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.ui.i18n.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 词库 -> 英文词库：直接可视化管理 `cyime_en_memory.txt` 里的个人英文自造词与 `cyime_en_pins.txt` 固定词，
 * 支持搜索、添加、修改大小写/拼写、删除、导入与导出。
 */
@Composable
internal fun EnglishWordMemoryPanel(
    addRequestSignal: Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var words by remember { mutableStateOf<List<String>>(emptyList()) }
    var pins by remember { mutableStateOf<List<Triple<String, String, Int>>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var editingOriginal by remember { mutableStateOf<String?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }
    var draftError by remember { mutableStateOf<String?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedWords by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmBatchDelete by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            val (loadedWords, loadedPins) = withContext(Dispatchers.IO) {
                val rimeDir = SchemaManager.getRimeDir(context)
                EnglishWordMemory.allWords(rimeDir) to EnglishCandidatePins.allPins(rimeDir)
            }
            words = loadedWords
            pins = loadedPins
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(addRequestSignal) {
        if (addRequestSignal > 0) {
            editingOriginal = null
            draftText = ""
            draftError = null
            showEditor = true
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val importedCount = withContext(Dispatchers.IO) {
                val rimeDir = SchemaManager.getRimeDir(context)
                var added = 0
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.useLines { lines ->
                        lines.forEach { line ->
                            val token = line.trim().substringBefore('\t').trim()
                            if (token.isNotEmpty() && !token.startsWith("#")) {
                                if (EnglishWordMemory.addWord(rimeDir, token) == EnglishWordMemory.RenameResult.SAVED) {
                                    added++
                                }
                            }
                        }
                    }
                }
                added
            }
            message = if (importedCount > 0) "已导入 $importedCount 个英文词" else "未发现可导入的新英文词"
            reload()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val rimeDir = SchemaManager.getRimeDir(context)
                val all = EnglishWordMemory.allWords(rimeDir).asReversed()
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { out ->
                        all.forEach { out.write(it); out.newLine() }
                    }
                    true
                }.getOrDefault(false)
            }
            message = if (ok) "已导出 cyime_en_memory.txt" else "导出失败"
        }
    }

    val filteredWords = remember(words, query) {
        if (query.isBlank()) words else words.filter { it.contains(query.trim(), ignoreCase = true) }
    }
    val filteredPins = remember(pins, query) {
        if (query.isBlank()) pins else pins.filter { (prefix, word, _) ->
            prefix.contains(query.trim(), ignoreCase = true) || word.contains(query.trim(), ignoreCase = true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        DictionarySearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "搜索英文自造词",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.settingsGutterScroll(listState).weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
        ) {
            item(key = "en_memory_actions") {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectionMode) {
                            val allFilteredSelected = filteredWords.isNotEmpty() && filteredWords.all { it in selectedWords }
                            TextButton(
                                onClick = {
                                    selectedWords = if (allFilteredSelected) {
                                        selectedWords - filteredWords.toSet()
                                    } else {
                                        selectedWords + filteredWords
                                    }
                                },
                                enabled = filteredWords.isNotEmpty(),
                            ) { Text(if (allFilteredSelected) "取消全选" else "全选当前") }
                            TextButton(
                                onClick = { confirmBatchDelete = true },
                                enabled = selectedWords.isNotEmpty(),
                            ) {
                                Text(
                                    "删除所选(${selectedWords.size})",
                                    color = if (selectedWords.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = {
                                selectionMode = false
                                selectedWords = emptySet()
                            }) { Text("完成") }
                        } else {
                            TextButton(
                                onClick = { importLauncher.launch(arrayOf("text/*", "*/*")) },
                                modifier = Modifier.testTag("en-memory-import"),
                            ) { Text("从文件导入") }
                            if (words.isNotEmpty()) {
                                TextButton(
                                    onClick = { exportLauncher.launch(EnglishWordMemory.FILE_NAME) },
                                    modifier = Modifier.testTag("en-memory-export"),
                                ) { Text("导出") }
                                TextButton(
                                    onClick = {
                                        selectionMode = true
                                        selectedWords = emptySet()
                                    },
                                    modifier = Modifier.testTag("en-memory-batch-delete"),
                                ) { Text("批量删除") }
                            }
                        }
                    }
                    Text(
                        text = message ?: "仅列出个人自造词与自定义大小写词（${EnglishWordMemory.FILE_NAME}，当前 ${words.size} 条）。26 键手打英文后按回车（3 字母纯小写打 2 次）自动记住；此处词条在 26 键、九键、14 键与英文模式下通用，候选栏长按可改大小写或删除。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when {
                loading -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                words.isEmpty() -> item { DictionaryEmptyLine("还没有英文自造词，点右下角 + 添加") }
                filteredWords.isEmpty() -> item { DictionaryEmptyLine("没有找到匹配的英文词") }
                else -> itemsIndexed(filteredWords, key = { _, w -> "enw_$w" }) { row, word ->
                    val checked = word in selectedWords
                    SettingsGroupRow(row, filteredWords.size) {
                        SettingsListRow(
                            title = word,
                            detail = if (selectionMode) (if (checked) "已选中" else "点击选中") else "点击修改大小写或拼写",
                            modifier = Modifier.clickable {
                                if (selectionMode) {
                                    selectedWords = if (checked) selectedWords - word else selectedWords + word
                                } else {
                                    editingOriginal = word
                                    draftText = word
                                    draftError = null
                                    showEditor = true
                                }
                            },
                        ) {
                            if (selectionMode) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedWords = if (isChecked) selectedWords + word else selectedWords - word
                                    },
                                )
                            } else {
                                IconButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            val rimeDir = SchemaManager.getRimeDir(context)
                                            EnglishWordMemory.forget(rimeDir, word, exactCase = true)
                                            EnglishCandidatePins.unpinWordEverywhere(rimeDir, word)
                                        }
                                        reload()
                                    }
                                }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "删除$word",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (!loading && filteredPins.isNotEmpty()) {
                item(key = "en_pins_title") { SettingsGroupTitle("固定的英文候选", Modifier.padding(top = 12.dp)) }
                itemsIndexed(filteredPins, key = { _, (p, w, slot) -> "enpin_${p}_${w}_$slot" }) { row, (prefix, word, place) ->
                    SettingsGroupRow(row, filteredPins.size) {
                        SettingsListRow(
                            title = word,
                            detail = "前缀 $prefix，固定在第 $place 位",
                        ) {
                            TextButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        val rimeDir = SchemaManager.getRimeDir(context)
                                        EnglishCandidatePins.unpin(rimeDir, prefix, word)
                                    }
                                    reload()
                                }
                            }) { Text("取消固定") }
                        }
                    }
                }
            }
        }
    }

    if (confirmBatchDelete) {
        val targets = selectedWords.toList()
        AlertDialog(
            onDismissRequest = { confirmBatchDelete = false },
            title = { Text("确认删除所选英文词？") },
            text = { Text("将删除选中的 ${targets.size} 条个人英文词及其固定候选记录，此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmBatchDelete = false
                    scope.launch {
                        val deleted = withContext(Dispatchers.IO) {
                            val rimeDir = SchemaManager.getRimeDir(context)
                            val removed = EnglishWordMemory.forgetBatch(rimeDir, targets, exactCase = true)
                            targets.forEach { EnglishCandidatePins.unpinWordEverywhere(rimeDir, it) }
                            removed
                        }
                        selectionMode = false
                        selectedWords = emptySet()
                        message = "已批量删除 $deleted 个英文词"
                        reload()
                    }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchDelete = false }) { Text("取消") }
            },
        )
    }

    if (showEditor) {
        val original = editingOriginal
        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (original == null) "添加英文词" else "编辑英文词") },
            text = {
                Column {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it; draftError = null },
                        singleLine = true,
                        label = { Text("英文词（如 CJIME、GPT4、Obsidian）") },
                        isError = draftError != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (draftError != null) {
                        Text(
                            text = draftError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = draftText.trim()
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            val rimeDir = SchemaManager.getRimeDir(context)
                            if (original == null) EnglishWordMemory.addWord(rimeDir, target)
                            else EnglishWordMemory.rename(rimeDir, original, target, allowCreate = true)
                        }
                        when (res) {
                            EnglishWordMemory.RenameResult.SAVED -> {
                                showEditor = false
                                message = if (original == null) "已添加「$target」" else "已更新为「$target」"
                                reload()
                            }
                            EnglishWordMemory.RenameResult.UNCHANGED -> {
                                showEditor = false
                            }
                            EnglishWordMemory.RenameResult.INVALID -> {
                                draftError = "请输入 2 到 40 位英文字母（3 位以下需含大写或数字后缀）"
                            }
                            EnglishWordMemory.RenameResult.NOT_FOUND -> {
                                showEditor = false
                                Toast.makeText(context, "未找到该词条", Toast.LENGTH_SHORT).show()
                                reload()
                            }
                        }
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }) { Text("取消") }
            },
        )
    }
}
