package com.kingzcheung.xime.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.PersonalDictManager
import com.kingzcheung.xime.settings.PhraseLineBreaks
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.rime.RimeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class CustomPhraseUiState(
    val entries: List<DictEntry> = emptyList(),
    val filteredEntries: List<DictEntry> = emptyList(),
    val searchQuery: String = "",
    val isLoading: Boolean = true,
    val showAddDialog: Boolean = false,
    val showEditDialog: Boolean = false,
    val editIndex: Int = -1,
    val editWord: String = "",
    val editCode: String = "",
    val editWeight: String = "",
    /** 编辑框里的「固定在第几位」，空＝不固定。 */
    val editPlace: String = "",
    /** 固定的词（长按候选固定的、短语填了第几位的），按编码排。 */
    val pins: List<PinnedWord> = emptyList(),
    /** 界面展示与批量取消用的分组结果（同短语同位置在不同键位展开出的编码合并为一行）。 */
    val pinGroups: List<PinnedWordGroup> = emptyList(),
    /** loadPins 时缓存的短语展开编码表（原编码 -> 已启用键盘上的编码列表），供 placeOf 无分配查表。 */
    val phraseTypedCodes: Map<String, List<String>> = emptyMap(),
    /** 从文件导入、导出短语以后的结果（#298）；没导入导出过是 null。 */
    val importMessage: String? = null,
)

/** 一条固定：编码（九键是数字）、词、第几位（0 排第一）。 */
data class PinnedWord(val code: String, val word: String, val place: Int)

/** 固定列表的一行展示项；多键位展开出的同源编码合并在此（如自定义 18 键的 yx / yX）。 */
data class PinnedWordGroup(val codes: List<String>, val word: String, val place: Int) {
    val displayCode: String get() = codes.joinToString(" / ")
}

/**
 * 将同一 (word, place) 且同属某条自定义短语展开编码集合的固定记录合并为一行。
 * 未命中任何短语展开集合的固定（如长按固定或已停用键盘遗留的旧编码）保持独立行，确保无损可见、可取消。
 */
internal fun groupPinnedWords(
    pins: List<PinnedWord>,
    entries: List<DictEntry>,
    phraseTypedCodes: Map<String, List<String>>,
): List<PinnedWordGroup> {
    if (pins.isEmpty()) return emptyList()
    val byWordAndPlace = pins.withIndex().groupBy { it.value.word to it.value.place }
    val consumed = BooleanArray(pins.size)
    val groups = mutableListOf<Pair<Int, PinnedWordGroup>>()

    for (entry in entries) {
        val rawCode = entry.code.trim()
        val expanded = phraseTypedCodes[rawCode].orEmpty()
        if (expanded.size <= 1) continue
        val expandedSet = expanded.toSet()
        val matchingByPlace = byWordAndPlace.filter { (key, _) -> key.first == entry.word }
        for ((key, indexedPins) in matchingByPlace) {
            val hits = indexedPins.filter { !consumed[it.index] && it.value.code in expandedSet }
            if (hits.size < 2) continue
            hits.forEach { consumed[it.index] = true }
            val orderedCodes = expanded.filter { code -> hits.any { it.value.code == code } }
                .ifEmpty { hits.map { it.value.code } }
            groups += hits.minOf { it.index } to PinnedWordGroup(orderedCodes, key.first, key.second)
        }
    }

    for (i in pins.indices) {
        if (!consumed[i]) {
            val p = pins[i]
            groups += i to PinnedWordGroup(listOf(p.code), p.word, p.place)
        }
    }
    return groups.sortedBy { it.first }.map { it.second }
}

/** 「固定在第几位」能填的范围，和引擎（candidate_pins.h kMaxPlace）一致。 */
internal const val MAX_PHRASE_PLACE = com.kingzcheung.xime.settings.PhraseImport.MAX_PLACE

/** 编辑框里的位置：1…[MAX_PHRASE_PLACE] 才算，其它（空、0、太大、不是数字）都是不固定。 */
internal fun phrasePlace(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..MAX_PHRASE_PLACE }

class CustomPhraseViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private var schemaId: String? = null

    private val _uiState = MutableStateFlow(CustomPhraseUiState())
    val uiState: StateFlow<CustomPhraseUiState> = _uiState.asStateFlow()

    fun setSchema(id: String?) {
        if (schemaId == id) return
        schemaId = id
        loadEntries()
    }

    /** The phrases every keyboard shares (custom_phrase.txt); saving applies them to all enabled schemas. */
    fun loadShared() {
        schemaId = null
        loadEntries()
    }

    private fun loadEntries() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val entries = withContext(Dispatchers.IO) {
                PersonalDictManager.loadCustomPhrases(context, schemaId)
            }
            _uiState.update {
                it.copy(
                    entries = entries,
                    filteredEntries = filterEntries(entries, ""),
                    searchQuery = "",
                    isLoading = false
                )
            }
            loadPins()
        }
    }

    /** 固定的词从引擎读（cyime_pins.txt 由引擎管，长按固定和这里改的是同一份）。读不到就空着。 */
    private suspend fun loadPins(entriesSnapshot: List<DictEntry> = _uiState.value.entries) {
        val loaded = withContext(Dispatchers.IO) {
            try {
                if (!RimeConfigHelper.prepareEngine(context)) return@withContext null
                val pins = RimeEngine.getInstance().listPins().map { PinnedWord(it.code, it.text, it.place) }
                    .sortedWith(compareBy({ it.code }, { it.place }))
                val phraseCodes = entriesSnapshot
                    .map { it.code.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .associateWith { PersonalDictManager.phraseTypedCodes(context, it) }
                Triple(pins, groupPinnedWords(pins, entriesSnapshot, phraseCodes), phraseCodes)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
        } ?: return
        _uiState.update { it.copy(pins = loaded.first, pinGroups = loaded.second, phraseTypedCodes = loaded.third) }
    }

    private fun pinKey(code: String) = code.trim().filterNot { it == ' ' || it == '\'' }

    /** 这条短语现在固定在第几位（优先原编码，兼容仅剩展开编码如 18 键 yX 时防止产生孤儿固定）；没固定是 null。 */
    private fun placeOf(entry: DictEntry): Int? {
        val state = _uiState.value
        val raw = pinKey(entry.code)
        state.pins.firstOrNull { it.word == entry.word && it.code == raw }?.place?.takeIf { it > 0 }?.let { return it }
        val expanded = state.phraseTypedCodes[entry.code.trim()] ?: return null
        return state.pins.firstOrNull { it.word == entry.word && it.code in expanded && it.place > 0 }?.place
    }

    /**
     * 短语的「固定在第几位」：旧的那条（改了或删了）在各键盘编码下的固定先取消，新的有位置就按各键盘编码固定。
     * 没有填过位置的短语不碰引擎。
     */
    private suspend fun applyPlace(old: DictEntry?, new: DictEntry?, place: Int?) {
        val oldPinned = old != null && placeOf(old) != null
        if (!oldPinned && (new == null || place == null)) return
        withContext(Dispatchers.IO) {
            try {
                if (!RimeConfigHelper.prepareEngine(context)) return@withContext
                val engine = RimeEngine.getInstance()
                if (old != null && oldPinned)
                    PersonalDictManager.phraseTypedCodes(context, old.code).forEach { engine.unpinCode(it, old.word) }
                if (new != null && place != null)
                    PersonalDictManager.phraseTypedCodes(context, new.code).forEach { engine.pinCode(it, new.word, place) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
        }
        loadPins()
    }

    /** 固定的词那一组里点「取消」，同时取消同组内所有展开编码。 */
    fun unpinGroup(group: PinnedWordGroup) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    if (RimeConfigHelper.prepareEngine(context)) {
                        val engine = RimeEngine.getInstance()
                        group.codes.forEach { code -> engine.unpinCode(code, group.word) }
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {}
            }
            loadPins()
        }
    }

    /** 固定的词那一组里点「取消」。 */
    fun unpin(pin: PinnedWord) = unpinGroup(PinnedWordGroup(listOf(pin.code), pin.word, pin.place))

    fun addEntry(word: String, code: String, weight: Int? = null, place: Int? = null) {
        val trimmedWord = word.trim()
        val trimmedCode = code.trim()
        if (trimmedWord.isEmpty() || trimmedCode.isEmpty()) return
        viewModelScope.launch {
            val current = _uiState.value.entries
            val entry = DictEntry(PhraseLineBreaks.stored(trimmedWord), trimmedCode, weight)
            val updated = current + entry
            withContext(Dispatchers.IO) { PersonalDictManager.saveCustomPhrases(context, schemaId, updated) }
            _uiState.update {
                val query = it.searchQuery
                it.copy(entries = updated, filteredEntries = filterEntries(updated, query))
            }
            withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
            applyPlace(null, entry, place)
        }
    }

    /**
     * 从文件批量导入短语（#298），格式见 [com.kingzcheung.xime.settings.PhraseImport]。已有的不重复加；
     * 文件里给了排序的换成文件里的，给了「固定在第几位」的按各键盘编码固定（已有的短语也补上）。
     */
    fun importPhrases(uri: android.net.Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()?.let {
                    com.kingzcheung.xime.settings.PhraseImport.parse(com.kingzcheung.xime.settings.PhraseImport.decode(it))
                }
            }
            if (result == null) {
                _uiState.update { it.copy(importMessage = "无法打开文件") }
                return@launch
            }
            val current = _uiState.value.entries
            val plan = com.kingzcheung.xime.settings.PhraseImport.plan(current, result.lines)
            if (plan.added.isNotEmpty() || plan.updated.isNotEmpty()) {
                val updated = current.mapIndexed { i, entry -> plan.updated[i] ?: entry } + plan.added
                withContext(Dispatchers.IO) { PersonalDictManager.saveCustomPhrases(context, schemaId, updated) }
                _uiState.update { it.copy(entries = updated, filteredEntries = filterEntries(updated, it.searchQuery)) }
                withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
            }
            val pinned = pinAll(plan.pins)
            _uiState.update {
                it.copy(importMessage = com.kingzcheung.xime.settings.PhraseImport.message(
                    plan.added.size, plan.existing, result.skipped, plan.updated.size, pinned, result.badPlaces))
            }
        }
    }

    /** 导出我的短语到文件：每行「短语 Tab 编码 Tab 排序 Tab 固定在第几位」，再导入原样还原。 */
    fun exportPhrases(uri: android.net.Uri) {
        viewModelScope.launch {
            loadPins()
            val entries = _uiState.value.entries
            val pinned = entries.count { placeOf(it) != null }
            val ok = withContext(Dispatchers.IO) {
                val text = com.kingzcheung.xime.settings.PhraseImport.export(entries, ::placeOf)
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                }.getOrDefault(false)
            }
            _uiState.update {
                it.copy(importMessage = if (!ok) "无法写入文件"
                    else "已导出 ${entries.size} 条短语" + if (pinned > 0) "，其中 $pinned 条固定了位置" else "")
            }
        }
    }

    /**
     * 导入的「固定在第几位」：每条按各键盘打出的编码固定，和编辑框里填第几位一样（已经固定在别的位置的挪过去；
     * 同一编码同一位置只固定一个词，后固定的替换前者）。
     * 返回固定上的条数（引擎没起来是 0）。
     */
    private suspend fun pinAll(pins: List<Pair<DictEntry, Int>>): Int {
        if (pins.isEmpty()) return 0
        val count = withContext(Dispatchers.IO) {
            try {
                if (!RimeConfigHelper.prepareEngine(context)) return@withContext 0
                val engine = RimeEngine.getInstance()
                pins.count { (entry, place) ->
                    PersonalDictManager.phraseTypedCodes(context, entry.code).map { engine.pinCode(it, entry.word, place) }.any { it }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) { 0 }
        }
        loadPins()
        return count
    }

    fun updateEntry(index: Int, word: String, code: String, weight: Int? = null, place: Int? = null) {
        val trimmedWord = word.trim()
        val trimmedCode = code.trim()
        if (trimmedWord.isEmpty() || trimmedCode.isEmpty()) return
        viewModelScope.launch {
            val current = _uiState.value.entries.toMutableList()
            if (index < 0 || index >= current.size) return@launch
            val old = current[index]
            val entry = DictEntry(PhraseLineBreaks.stored(trimmedWord), trimmedCode, weight)
            current[index] = entry
            withContext(Dispatchers.IO) { PersonalDictManager.saveCustomPhrases(context, schemaId, current) }
            _uiState.update {
                val query = it.searchQuery
                it.copy(entries = current, filteredEntries = filterEntries(current, query))
            }
            withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
            applyPlace(old, entry, place)
        }
    }

    private val writeMutex = kotlinx.coroutines.sync.Mutex()

    fun deleteEntry(index: Int) {
        viewModelScope.launch {
            writeMutex.lock()
            try {
                val current = _uiState.value.entries.toMutableList()
                if (index < 0 || index >= current.size) return@launch
                val old = current.removeAt(index)
                withContext(Dispatchers.IO) { PersonalDictManager.saveCustomPhrases(context, schemaId, current) }
                _uiState.update {
                    val query = it.searchQuery
                    it.copy(entries = current, filteredEntries = filterEntries(current, query))
                }
                withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
                applyPlace(old, null, null)
            } finally {
                writeMutex.unlock()
            }
        }
    }

    /** 按条目快照批量删除短语，一次性落盘并清理关联固定候选，避免并发删除导致的索引漂移。 */
    fun deleteEntries(targets: Collection<DictEntry>) {
        if (targets.isEmpty()) return
        val remainingCounts = HashMap<DictEntry, Int>()
        targets.forEach { entry -> remainingCounts[entry] = (remainingCounts[entry] ?: 0) + 1 }
        viewModelScope.launch {
            writeMutex.lock()
            try {
                val all = _uiState.value.entries
                val removed = ArrayList<DictEntry>(targets.size)
                val kept = ArrayList<DictEntry>(all.size)
                for (entry in all) {
                    val count = remainingCounts[entry] ?: 0
                    if (count > 0) {
                        remainingCounts[entry] = count - 1
                        removed.add(entry)
                    } else {
                        kept.add(entry)
                    }
                }
                if (removed.isEmpty()) return@launch
                withContext(Dispatchers.IO) { PersonalDictManager.saveCustomPhrases(context, schemaId, kept) }
                _uiState.update {
                    val query = it.searchQuery
                    it.copy(
                        entries = kept,
                        filteredEntries = filterEntries(kept, query),
                        importMessage = "已批量删除 ${removed.size} 条短语",
                    )
                }
                withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
                val pinnedRemoved = removed.filter { placeOf(it) != null }
                if (pinnedRemoved.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        try {
                            if (!RimeConfigHelper.prepareEngine(context)) return@withContext
                            val engine = RimeEngine.getInstance()
                            pinnedRemoved.forEach { old ->
                                PersonalDictManager.phraseTypedCodes(context, old.code).forEach { code ->
                                    engine.unpinCode(code, old.word)
                                }
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {}
                    }
                    loadPins()
                }
            } finally {
                writeMutex.unlock()
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update {
            it.copy(
                searchQuery = query,
                filteredEntries = filterEntries(it.entries, query)
            )
        }
    }

    fun clearSearch() {
        setSearchQuery("")
    }

    fun showAddDialog() {
        _uiState.update { it.copy(showAddDialog = true, editWord = "", editCode = "", editWeight = "", editPlace = "", editIndex = -1) }
    }

    fun hideAddDialog() {
        _uiState.update { it.copy(showAddDialog = false) }
    }

    fun showEditDialog() {
        _uiState.update { it.copy(showEditDialog = true) }
    }

    fun hideEditDialog() {
        _uiState.update { it.copy(showEditDialog = false) }
    }

    fun setEditing(index: Int, entry: DictEntry) {
        _uiState.update { it.copy(
            editIndex = index,
            // 编辑框里是真的换行，存的时候再换成 U+2028。
            editWord = PhraseLineBreaks.typed(entry.word),
            editCode = entry.code,
            editWeight = entry.weight?.toString() ?: "",
            editPlace = placeOf(entry)?.toString() ?: ""
        ) }
    }

    fun setEditWord(word: String) {
        _uiState.update { it.copy(editWord = word) }
    }

    fun setEditCode(code: String) {
        _uiState.update { it.copy(editCode = code) }
    }

    fun setEditWeight(weight: String) {
        _uiState.update { it.copy(editWeight = weight) }
    }

    fun setEditPlace(place: String) {
        _uiState.update { it.copy(editPlace = place.filter(Char::isDigit).take(2)) }
    }

    private fun filterEntries(entries: List<DictEntry>, query: String): List<DictEntry> {
        if (query.isEmpty()) return entries
        val lowerQuery = query.lowercase(Locale.ROOT)
        return entries.filter {
            it.word.contains(query) ||
                it.code.contains(query, ignoreCase = true) ||
                it.code.lowercase(Locale.ROOT).contains(lowerQuery)
        }
    }
}
