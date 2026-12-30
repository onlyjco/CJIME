package com.kingzcheung.xime.rime

import com.kingzcheung.xime.util.FileLogger
import android.util.Log
import java.io.File
import java.util.concurrent.locks.ReentrantLock

data class RimeCandidate(
    val text: String,
    val comment: String,
    /** 用户以前打过的词（用户词库里上屏过的整词，两字以上），候选右上角标记。 */
    val learned: Boolean = false,
    /** 纠错候选逐音节的“实际敲的=正确拼音”（完整整段，供编码区与输入框原地标红对齐）；非纠错为空；见 [CorrectionMarks]。 */
    val correction: String = "",
    /** 候选下方小字纠错提示是否仅展示发生改动的音节（如停顿补算的 `cyime_omission` 候选，避免重复整句）。 */
    val compactCorrection: Boolean = false,
)

/**
 * 批量查询当前 composition 状态。
 *
 * 通过 JNI 一次性返回 input/preedit/commit/candidates/paging/ascii_mode，
 * 避免 updateUI 中多次独立 JNI 调用带来的固定开销。
 */
data class RimeComposition @JvmOverloads constructor(
    val input: String,
    val preedit: String,
    val committedText: String,
    val candidates: Array<RimeCandidate>,
    val hasNextPage: Boolean,
    val hasPrevPage: Boolean,
    val isAsciiMode: Boolean,
    /** Engine composition revision; zero denotes no valid snapshot. */
    val engineRevision: Long = 0L,
) {
    internal var traceEventId: Int = 0
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RimeComposition) return false
        return input == other.input &&
                preedit == other.preedit &&
                committedText == other.committedText &&
                candidates.contentEquals(other.candidates) &&
                hasNextPage == other.hasNextPage &&
                hasPrevPage == other.hasPrevPage &&
                engineRevision == other.engineRevision &&
                isAsciiMode == other.isAsciiMode
    }

    override fun hashCode(): Int {
        var result = input.hashCode()
        result = 31 * result + preedit.hashCode()
        result = 31 * result + committedText.hashCode()
        result = 31 * result + candidates.contentHashCode()
        result = 31 * result + hasNextPage.hashCode()
        result = 31 * result + hasPrevPage.hashCode()
        result = 31 * result + isAsciiMode.hashCode()
        return 31 * result + engineRevision.hashCode()
    }
}

data class RimeProcessResult @JvmOverloads constructor(
    val processed: Boolean,
    val committedText: String,
    val inputText: String,
    val preeditText: String,
    val candidates: Array<RimeCandidate>,
    val isAsciiMode: Boolean,
    val hasNextPage: Boolean,
    val hasPrevPage: Boolean,
    /**
     * T9 左侧面板状态（格式 STATE;PINYIN;DIGIT_LEN;SEL_DIGITS;PANEL_DIGITS;LEFT_LOCKED）。
     * 由 JNI 在 T9 会话活跃时填充，非 T9 场景为空字符串。
     */
    val t9PanelState: String = "",
    /**
     * T9 首音节候选（"pinyin|digitLength" 逗号分隔，如 "ji|2,li|2,j|1"）。
     * 由 JNI 一次计算，避免 Kotlin 侧重复取数。
     */
    val t9SyllableOptions: String = "",
    val engineRevision: Long = 0L,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RimeProcessResult) return false
        return processed == other.processed &&
                committedText == other.committedText &&
                inputText == other.inputText &&
                preeditText == other.preeditText &&
                candidates.contentEquals(other.candidates) &&
                isAsciiMode == other.isAsciiMode &&
                hasNextPage == other.hasNextPage &&
                hasPrevPage == other.hasPrevPage &&
                t9PanelState == other.t9PanelState &&
                t9SyllableOptions == other.t9SyllableOptions && engineRevision == other.engineRevision
    }

    override fun hashCode(): Int {
        var result = processed.hashCode()
        result = 31 * result + committedText.hashCode()
        result = 31 * result + inputText.hashCode()
        result = 31 * result + preeditText.hashCode()
        result = 31 * result + candidates.contentHashCode()
        result = 31 * result + isAsciiMode.hashCode()
        result = 31 * result + hasNextPage.hashCode()
        result = 31 * result + hasPrevPage.hashCode()
        result = 31 * result + t9PanelState.hashCode()
        result = 31 * result + t9SyllableOptions.hashCode()
        return 31 * result + engineRevision.hashCode()
    }
}

/** 将一次按键得到的完整结果转为 RimeComposition，供 T9 控制器复用，避免重复 JNI。 */
fun RimeProcessResult.toComposition(): RimeComposition {
    return RimeComposition(
        input = inputText,
        preedit = preeditText,
        committedText = committedText,
        candidates = candidates,
        hasNextPage = hasNextPage,
        hasPrevPage = hasPrevPage,
        isAsciiMode = isAsciiMode,
        engineRevision = engineRevision,
    )
}

class RimeEngine {

    companion object {
        private const val TAG = "RimeEngine"
        private const val DEFAULT_RIME_SELECT_KEYS = "1234567890"
        private var instance: RimeEngine? = null
        private var deploymentCallback: ((Boolean, String) -> Unit)? = null

        /** 全局 Rime 引擎锁 — 所有 native 调用必须通过此锁同步 */
        val rimeLock = ReentrantLock(true)

        init {
            System.loadLibrary("rime_jni")
        }

        fun getInstance(): RimeEngine {
            return instance ?: synchronized(this) {
                instance ?: RimeEngine().also { instance = it }
            }
        }

        fun isInitialized(): Boolean = instance?.isInitialized ?: false

        /**
         * 检查指定的 Rime 模块是否已注册（用于验证插件集成）
         */
        fun isModuleRegistered(moduleName: String): Boolean {
            val engine = instance ?: return false
            if (!engine.isInitialized) return false
            return engine.nativeIsModuleRegistered(moduleName)
        }

        fun setDeploymentCallback(callback: (isDeploying: Boolean, message: String) -> Unit) {
            deploymentCallback = callback
        }
    }

    @Volatile
    private var isInitialized = false
    private val initLock = Any()

    /**
     * 会话被换掉（新建会话、部署、维护后重载、初始化/销毁）就加一。[schemaAppliedGeneration] 等于它，
     * 说明眼下这个会话已经完整切过一次方案、之后没被换过：输入法服务重建时不必再切一遍同一方案。
     * 重切同一方案会重建翻译器和词典，内存紧、页缓存被回收时要 20 多秒（平板 11-05..11-08 日志）。
     */
    private val sessionGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile private var schemaAppliedGeneration = -1L
    private fun sessionReplaced() {
        sessionGeneration.incrementAndGet()
        appliedNeighbors = ""
        appliedTapSpatial = ""
    }

    /** 当前会话已完整切过方案时返回它的代号；没有会话、或会话之后被换过时返回 null。 */
    internal fun liveSchemaGeneration(): Long? {
        val generation = sessionGeneration.get()
        return generation.takeIf { isInitialized && nativeHasSession() && schemaAppliedGeneration == it }
    }

    private fun createSession(): Boolean = nativeCreateSession().also { if (it) sessionReplaced() }
    @Volatile
    private var userDataDir: String = ""
    private var sharedDataDir: String = ""
    @Volatile private var mergedAlphabet: Pair<String, String>? = null
    @Volatile private var mergedSelectKeys: Pair<String, String>? = null

    private fun mergedSpellerAlphabet(): String {
        val schema = nativeGetCurrentSchema().orEmpty()
        readAuxCode(schema)
        if (mergedSelectKeys?.first != schema) {
            val alt = nativeGetSchemaString(schema, "menu/alternative_select_keys").orEmpty()
            mergedSelectKeys = schema to alt.ifEmpty { DEFAULT_RIME_SELECT_KEYS }
        }
        return mergedAlphabet?.takeIf { it.first == schema }?.second ?: run {
            nativeGetSchemaString(schema, "speller/alphabet").orEmpty().also { mergedAlphabet = schema to it }
        }
    }

    /**
     * 双拼辅助码：（方案，会话代号，开着没有）。补丁写了 cyime_aux_code/table 才算开着（SpellingPatches.auxCodeParts），
     * 部署、换方案后会话代号变了就重读，设置刚改、还没部署完时照旧是关的。
     */
    @Volatile private var auxCode: Triple<String, Long, Boolean>? = null

    private fun readAuxCode(schema: String) {
        val generation = sessionGeneration.get()
        if (auxCode?.let { it.first == schema && it.second == generation } == true) return
        auxCode = Triple(schema, generation,
            !nativeGetSchemaString(schema, com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_MARK).isNullOrEmpty())
    }

    /** 不加锁：[schemaId] 的辅助码开着（` 打字中送进 Rime，Shift 键换成「辅」）。还没读过时返回 false，按键队列下一键就读到。 */
    internal fun auxCodeActive(schemaId: String): Boolean =
        auxCode?.takeIf { it.first == schemaId && it.second == sessionGeneration.get() }?.third == true

    /** 按键队列里先读一次当前方案的字母表，屏幕键盘线程随后可以不加锁地查 [spellerAlphabetHas]。 */
    internal fun warmSpellerAlphabet() { locked(keepSpeculation = true) { mergedSpellerAlphabet() } }

    /**
     * 不加锁：当前方案（[schemaId]）的 speller/alphabet 里有没有 [c]。还没读过（刚部署、刚重载）时返回 false，
     * 照旧按标点处理；按键队列下一次 [warmSpellerAlphabet] 或切换方案后就有了（#87）。
     */
    internal fun spellerAlphabetHas(schemaId: String, c: Char): Boolean =
        mergedAlphabet?.takeIf { it.first == schemaId }?.second?.contains(c) == true

    /** 不加锁：当前方案（[schemaId]）的候选选词键（menu/alternative_select_keys，未配置时默认 1234567890）是否包含 [c]。 */
    internal fun selectKeyHas(schemaId: String, c: Char): Boolean {
        val keys = mergedSelectKeys?.takeIf { it.first == schemaId }?.second ?: DEFAULT_RIME_SELECT_KEYS
        return c in keys
    }

    /** 不加锁：[schemaId] 的字母表已经读过（读到空串也算），辅助码也读过（换过会话要重读）。 */
    internal fun spellerAlphabetKnown(schemaId: String): Boolean = mergedAlphabet?.first == schemaId &&
        auxCode?.let { it.first == schemaId && it.second == sessionGeneration.get() } == true

    internal fun mergedLetterKeyCode(letter: Char): Int = locked(keepSpeculation = true) {
        // An intentionally customized old schema must remain usable and must not be overwritten.
        if (letter.uppercaseChar() in mergedSpellerAlphabet()) letter.uppercaseChar().code else letter.lowercaseChar().code
    }

    /**
     * 管理路径（初始化/部署/会话创建/方案切换等）：阻塞等待锁。
     * 这类调用在后台线程执行，等待部署/编译完成是预期行为。
     */
    private inline fun <T> locked(keepSpeculation: Boolean = false, block: () -> T): T {
        val requested = System.nanoTime()
        rimeLock.lock()
        val acquired = System.nanoTime()
        try {
            RimeCommandContext.check()
            if (!keepSpeculation) settleSpeculation()
            return block()
        } finally {
            // 可重入锁嵌套时只记最外层，避免同一段原生时间重复计入。
            val outermost = rimeLock.holdCount == 1
            rimeLock.unlock()
            val heldNanos = System.nanoTime() - acquired
            if (outermost) {
                EngineTimeMeter.add(heldNanos)
                EngineTimeMeter.addLockWait(acquired - requested)
                EngineTimeMeter.incLocks()
            }
            val waitMs = (acquired - requested) / 1_000_000
            val heldMs = heldNanos / 1_000_000
            if (waitMs >= 100 || heldMs >= 100) {
                FileLogger.w("InputLatency", "engine_wait_ms=$waitMs engine_held_ms=$heldMs")
            }
        }
    }

    /**
     * 输入/查询路径：非阻塞获取锁。拿不到锁（如全量部署持锁中）立即返回
     * [defaultValue] 而不等待，避免主线程 UI（updateUI → getComposition 等）
     * 被 20+ 秒的部署阻塞导致 ANR。拿不到锁时不进入 native，并发安全。
     */
    private inline fun <T> tryLocked(defaultValue: T, keepSpeculation: Boolean = false, block: () -> T): T {
        // Queued input must wait for ownership rather than interpreting 'busy'
        // as an empty result. Unqueued UI probes keep their nonblocking contract.
        if (RimeCommandContext.validity.get() != null &&
            android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) return locked(keepSpeculation, block)
        if (!rimeLock.tryLock()) return defaultValue
        try {
            RimeCommandContext.check()
            if (!keepSpeculation) settleSpeculation()
            return block()
        } finally {
            rimeLock.unlock()
        }
    }

    private val candidateRevision = java.util.concurrent.atomic.AtomicLong(1L)
    private val candidateRefinements = CandidateRefinements()

    /** 按下时先算的那一键，见 [KeySpeculation]。只在锁内用。 */
    private val keySpeculation = KeySpeculation(object : KeySpeculation.Ops<RimeProcessResult> {
        override fun input(): String = nativeGetInput().orEmpty()
        override fun process(keycode: Int): RimeProcessResult = nativeProcessKeyAndGetResult(keycode, 0)
        override fun processed(result: RimeProcessResult): Boolean = result.processed
        override fun committed(result: RimeProcessResult): String = result.committedText
        override fun restore(input: String): Boolean {
            if (!nativeHasSession()) return false
            nativeSetInput(input)
            return nativeGetInput().orEmpty() == input
        }
        override fun revision(): Long = candidateRevision.get()
        override fun report(event: String) = FileLogger.w("KeySpeculation", event)
    })

    /** 最近一次写进引擎的邻键表与触点空间证据（锁内读写）；与抬手时不一致就不取用先算结果。 */
    private var appliedNeighbors = ""
    private var appliedTapSpatial = ""

    private fun speculationTag(neighbors: String, tapSpatial: String, leftContext: String?): String =
        "$neighbors\u0000$tapSpatial\u0000${leftContext.orEmpty()}"

    /** 有先算的键挂着时撤掉（会话没了就直接丢）。进锁的操作默认都先调它，见 [locked]。 */
    private fun settleSpeculation() {
        if (!keySpeculation.hasPending) return
        if (nativeHasSession()) {
            keySpeculation.revert(if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) "main" else "worker")
        } else keySpeculation.drop()
    }

    /**
     * 字母键按下时调用（按键队列线程）：仅在已有编码、光标在末尾、无已选段、第一页时
     * 把这个键先送进引擎，结果留给抬手时的 [processQueuedKeyAndGetResult]。
     */
    @androidx.annotation.WorkerThread
    internal fun speculateKey(
        keycode: Int,
        schemaId: String,
        neighbors: String,
        tapSpatialFor: ((String) -> String)? = null,
    ): Boolean {
        if (!isInitialized) return false
        return locked {
            if (!nativeHasSession() || nativeIsMaintaining() || nativeIsAsciiMode() ||
                nativeGetCurrentSchema() != schemaId ||
                !nativeT9GetRemainingDigits().isNullOrEmpty() || nativeHasPrevPage()) return@locked false
            val snapshot = nativePinyinEditSnapshot()
            val input = snapshot.getOrNull(0) ?: return@locked false
            // 仅在已有编码时先算：首键抬手时需经 IPC 读 leftContext，且长句续打时收益最大。
            if (input.isEmpty()) return@locked false
            // 光标在末尾、没有已选定的段、没手动选过音节：这时恢复成按下前的编码能撤得干净。
            if (snapshot.getOrNull(1)?.toIntOrNull() != input.length || snapshot.getOrNull(2) != "0") return@locked false
            if (nativePinyinSyllablesChosen() != 0) return@locked false
            val prevTapSpatial = appliedTapSpatial
            val tapSpatial = tapSpatialFor?.invoke(input).orEmpty()
            nativeSetNeighborMap(neighbors)
            appliedNeighbors = neighbors
            nativeSetTapSpatial(tapSpatial)
            appliedTapSpatial = tapSpatial
            val tag = speculationTag(neighbors, tapSpatial, t9LeftContext)
            val started = keySpeculation.begin(keycode, tag)
            if (!started && tapSpatial != prevTapSpatial) {
                nativeSetTapSpatial(prevTapSpatial)
                appliedTapSpatial = prevTapSpatial
            }
            started
        }
    }

    /** Only a tap may use this hint, and it must still verify the candidate in the new menu. */
    internal fun refinedRevision(revision: Long): Long? =
        candidateRefinements.resolve(revision, candidateRevision.get())

    internal fun currentCandidateRevision(): Long = candidateRevision.get()

    data class SentenceEditSnapshot(
        val input: String, val sentence: String, val boundaries: List<Int>, val revision: Long,
        /** 整句每个字的读音（首选注释拆开）；拆不出一字一音时空。只拿来显示，不参与查词。 */
        val readings: List<String> = emptyList(),
    )

    internal fun sentenceEditSnapshot(revision: Long): SentenceEditSnapshot? = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsAsciiMode() || candidateRevision.get() != revision) return@locked null
        val values = nativeSentenceEditSnapshot()
        if (values.size < 5) return@locked null
        val boundaries = values.drop(2).map { it.toIntOrNull() ?: return@locked null }
        val readings = nativeGetCandidatesWithComments()?.firstOrNull()?.takeIf { it.getOrNull(0) == values[1] }
            ?.getOrNull(1).orEmpty().split(' ', '\'').filter { it.isNotEmpty() }
            .takeIf { it.size == values[1].length && it.all { r -> r.all { c -> c in 'a'..'z' || c == 'ü' } } }.orEmpty()
        SentenceEditSnapshot(values[0], values[1], boundaries, revision, readings)
    }

    data class SentenceEditCandidate(
        val text: String, val code: String, val selected: List<PinyinSyllableOption> = emptyList(),
    )
    data class SentenceEditCandidates(val words: List<SentenceEditCandidate>, val options: List<PinyinSyllableOption>)

    internal fun sentenceEditCandidates(snapshot: SentenceEditSnapshot, code: String,
        selected: List<PinyinSyllableOption>, originalBegin: Int, originalEnd: Int): SentenceEditCandidates = locked {
        if (candidateRevision.get() != snapshot.revision || !nativeHasSession())
            return@locked SentenceEditCandidates(emptyList(), emptyList())
        val selectedIds = selected.flatMap { listOf(it.syllableId, it.start, it.end) }.toIntArray()
        val records = nativeSentenceEditCandidates(code, selectedIds, originalBegin, originalEnd)
        val options = parsePinyinSyllableOptions(records.filter { it.startsWith('\u001f') }
            .map { it.drop(1) }.toTypedArray(), code, 0)
        val words = records.filterNot { it.startsWith('\u001f') }.mapNotNull { record ->
            val split = record.indexOf('\t')
            val length = record.substring(0, split.takeIf { it >= 0 } ?: return@mapNotNull null).toIntOrNull()
                ?: return@mapNotNull null
            val text = record.substring(split + 1)
            if (length !in 1..code.length || text.isEmpty()) null
            else if (selected.any { it.start < length && it.end > length }) null
            else SentenceEditCandidate(text, code.take(length), selected.filter { it.end <= length })
        }.distinct()
        SentenceEditCandidates(words, options)
    }

    internal fun applySentenceEdit(snapshot: SentenceEditSnapshot, start: Int, end: Int,
                                   segments: List<SentenceEditCandidate>): RimeProcessResult? {
        val result = editPinyinAndReadState {
            val code = segments.joinToString("") { it.code }
            val replacement = segments.joinToString("") { it.text }
            val lengths = segments.flatMap { listOf(it.code.length, it.text.length) }.toIntArray()
            val choices = segments.flatMap { segment ->
                listOf(segment.selected.size) + segment.selected.flatMap { listOf(it.syllableId, it.start, it.end) }
            }.toIntArray()
            if (candidateRevision.get() != snapshot.revision || !nativeHasSession() ||
                !nativeApplySentenceEdit(snapshot.input, snapshot.sentence, start, end, code, replacement, lengths, choices)) false
            else { candidateRevision.incrementAndGet(); true }
        } ?: return null
        val normalized = locked {
            val comp = nativeGetComposition()
            if (comp.input == result.inputText && comp.preedit.isNotEmpty() && comp.preedit != result.preeditText) {
                result.copy(preeditText = displayPreedit(result.inputText, comp.preedit, result.candidates))
            } else result
        }
        if (!doublePinyinKeysPreedit || normalized.inputText.isEmpty() || normalized.preeditText != normalized.inputText) return normalized
        val updated = sentenceEditSnapshot(normalized.engineRevision) ?: return normalized
        if (updated.input != normalized.inputText) return normalized
        val formatted = buildString {
            updated.boundaries.zipWithNext().forEachIndexed { index, (startOffset, endOffset) ->
                if (startOffset < 0 || endOffset > updated.input.length || startOffset > endOffset) return normalized
                if (startOffset == endOffset) return@forEachIndexed
                val prevAscii = index > 0 && updated.sentence.getOrNull(index - 1)?.code?.let { it < 128 } == true
                val currAscii = updated.sentence.getOrNull(index)?.code?.let { it < 128 } == true
                if (index > 0 && !(prevAscii && currAscii) && lastOrNull() != '\'' && lastOrNull()?.isWhitespace() != true &&
                    updated.input[startOffset] != '\'' && !updated.input[startOffset].isWhitespace()) append('\'')
                var pieceStart = startOffset
                if (lastOrNull() == '\'' && updated.input[pieceStart] == '\'') {
                    while (pieceStart < endOffset && updated.input[pieceStart] == '\'') pieceStart++
                }
                if (pieceStart < endOffset) append(updated.input, pieceStart, endOffset)
            }
        }
        return normalized.copy(preeditText = formatted)
    }

    private external fun nativeSentenceEditSnapshot(): Array<String>
    private external fun nativeSentenceEditCandidates(code: String, selected: IntArray, originalBegin: Int, originalEnd: Int): Array<String>
    private external fun nativeApplySentenceEdit(input: String, sentence: String, start: Int, end: Int,
                                                  code: String, replacement: String, lengths: IntArray, choices: IntArray): Boolean

    /**
     * 局部修改确认后（单段 kSelected）在有编码显示时推进至新段，
     * 保留已确认前缀不被覆盖，并让后续新编码以该前缀作为 Rime 左侧上下文联想。
     */
    internal fun advanceConfirmedSentenceEdit(): Boolean = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsAsciiMode()) false
        else if (nativeAdvanceConfirmedSentenceEdit()) {
            candidateRevision.incrementAndGet()
            true
        } else false
    }
    private external fun nativeAdvanceConfirmedSentenceEdit(): Boolean

    /** 26 键全拼/双拼滑行批量落盘：在引擎锁内一次性把滑行编码写入光标处，替代逐字母重算。 */
    @androidx.annotation.WorkerThread
    internal fun insertGlideCode(code: String): Boolean = mutateLocked {
        if (!isInitialized || !nativeHasSession() || nativeIsAsciiMode() || code.isEmpty()) return@mutateLocked false
        nativeInsertGlideCode(code)
    }
    private external fun nativeInsertGlideCode(code: String): Boolean

    /**
     * 候选栏右侧「辅」键的纯引擎切换命令：核对方案与候选版本，仅操作 Rime 组合串，
     * 绝不向宿主输入框发送普通退格，彻底避免连点退出或队列竞争误删正文，同时在剪贴板搜索框与主框共用。
     */
    @androidx.annotation.WorkerThread
    internal fun toggleAuxCodeInEngine(
        expectedSchema: String,
        expectedRevision: Long,
        trigger: String,
    ): RimeProcessResult? = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining() || nativeIsAsciiMode()) return@locked null
        if (nativeGetCurrentSchema().orEmpty() != expectedSchema) return@locked null
        if (candidateRevision.get() != expectedRevision) return@locked null
        val currentInput = nativeGetInput().orEmpty()
        if (currentInput.isEmpty() || trigger.length != 1) return@locked null
        val idx = currentInput.lastIndexOf(trigger)
        if (idx < 0) {
            candidateRevision.incrementAndGet()
            enforceAsciiWidth()
            val res = withDisplayPreedit(nativeProcessKeyAndGetResult(trigger[0].code, 0))
            if (res.processed) res else null
        } else {
            val count = currentInput.length - idx
            candidateRevision.incrementAndGet()
            var steps = 0
            while (steps < count) {
                val now = nativeGetInput().orEmpty()
                if (now.length <= idx) break
                nativeProcessKey(0xff08, 0)
                val after = nativeGetInput().orEmpty()
                if (after == now) break
                steps++
            }
            getProcessResult(true)
        }
    }

    internal fun glidePreviewRevision(): Long = candidateRevision.get()

    /** Preview a glide in an isolated Rime session without mutating the active composition. */
    internal fun glidePreview(code: String, revision: Long): RimeProcessResult? = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsAsciiMode() || candidateRevision.get() != revision) return@locked null
        val values = nativeGlidePreview(code)
        if (values.size < 3 || candidateRevision.get() != revision) return@locked null
        val candidates = values.drop(3).chunked(2).mapNotNull { pair ->
            if (pair.size == 2) RimeCandidate(pair[0], pair[1]) else null
        }.toTypedArray()
        RimeProcessResult(true, "", values[0], displayPreedit(values[0], values[1], candidates),
            candidates, false, values[2] == "1", false, engineRevision = revision)
    }
    private external fun nativeGlidePreview(code: String): Array<String>

    /** A successful lock acquisition starts a mutation, invalidating previously published candidates. */
    private inline fun <T> mutateLocked(block: () -> T): T = locked {
        candidateRevision.incrementAndGet()
        block()
    }

    private inline fun <T> tryMutating(defaultValue: T, block: () -> T): T = tryLocked(defaultValue) {
        candidateRevision.incrementAndGet()
        block()
    }

    private fun notifyDeploymentStatus(isDeploying: Boolean, message: String) {
        deploymentCallback?.invoke(isDeploying, message)
    }

    fun initialize(userDataDir: String, sharedDataDir: String) {
        if (!isInitialized) {
            synchronized(initLock) {
                if (!isInitialized) {
                    try {
                        candidateRevision.incrementAndGet()
                        phraseReadings = null
                        mergedEditReading = null
                        this.userDataDir = userDataDir
                        this.sharedDataDir = sharedDataDir
                        notifyDeploymentStatus(true, "正在加载输入法引擎...")
                        nativeInitialize(userDataDir, sharedDataDir, com.kingzcheung.xime.BuildConfig.VERSION_NAME)
                        mergedAlphabet = null
                        mergedSelectKeys = null
                        sessionReplaced()
                        isInitialized = true
                        com.kingzcheung.xime.model.CandidateModelAssets.onModelFilesChanged = { clearT9ModelCache() }

                        // 部署后主动触发：为已部署目录中所有 T9 方案打九键特有补丁
                        // （t9 四要素 + 个人词库 packs 兜底），保证第三方九键方案
                        // 首次使用前 custom.yaml 健康、用户词典生效。
                        ensureT9SchemaPatchesForDeployedSchemas(userDataDir)

                        // startup 只初始化引擎，不创建 session
                        // session 在第一次使用时延迟创建（ensureSession）
                        // 部署在后台异步运行，不阻塞

                        notifyDeploymentStatus(false, "")
                    } catch (e: Exception) {
                        FileLogger.e(TAG, "Error during Rime initialization", e)
                        notifyDeploymentStatus(false, "初始化失败")
                    }
                }
            }
        }
    }

    fun ensureSession(timeoutMs: Long = 60000L): Boolean {
        if (!isInitialized) return false

        // Quick check without lock — native calls are thread-safe reads
        if (nativeHasSession() && getAvailableSchemas().isNotEmpty()) return true

        // 等待编译完成（不持有 rimeLock，避免阻塞主线程 UI 操作）
        var waited = 0L
        while (nativeIsMaintaining() && waited < timeoutMs) {
            try {
                Thread.sleep(1000)
            } catch (_: InterruptedException) {
                return false
            }
            waited += 1000
        }

        locked {
            waited = 0L
            while (waited < timeoutMs) {
                if (!nativeHasSession()) {
                    createSession()
                }
                if (getAvailableSchemas().isNotEmpty()) {
                    return true
                }
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    return false
                }
                waited += 1000
            }
            FileLogger.w(TAG, "ensureSession: schemas not available after ${timeoutMs}ms, deployment may still be running")
            return false
        }
    }

    fun isMaintaining(): Boolean {
        return nativeIsMaintaining()
    }

    /** 引擎是否繁忙（维护中或 rimeLock 被占用）：非阻塞探测，供 UI 立即反馈使用。 */
    fun isEngineBusy(): Boolean {
        return nativeIsMaintaining() || rimeLock.isLocked
    }

    fun getCurrentSchema(): String {
        if (!nativeHasSession()) return ""
        // 方案不随先算的字母变：不撤先算的键。
        return tryLocked("", keepSpeculation = true) {
            nativeGetCurrentSchema() ?: ""
        }
    }

    fun processKey(keycode: Int, mask: Int): Boolean {
        if (!isInitialized) return false
        return tryMutating(false) {
            if (!nativeHasSession() && !createSession()) return@tryMutating false
            enforceAsciiWidth()
            nativeProcessKey(keycode, mask)
        }
    }

    fun processKeyAndGetResult(keycode: Int, mask: Int): RimeProcessResult {
        if (!isInitialized) return RimeProcessResult(false, "", "", "", emptyArray(), false, false, false)
        return tryMutating(RimeProcessResult(false, "", "", "", emptyArray(), false, false, false)) {
            if (!nativeHasSession() && !createSession())
                return@tryMutating RimeProcessResult(false, "", "", "", emptyArray(), false, false, false)
            enforceAsciiWidth()
            withDisplayPreedit(nativeProcessKeyAndGetResult(keycode, mask))
        }
    }

    /** 后台按键队列必须等待引擎锁，不能把短暂繁忙伪装成未处理并直接上屏字母。 */
    @androidx.annotation.WorkerThread
    fun processQueuedKeyAndGetResult(keycode: Int, mask: Int): RimeProcessResult = locked(keepSpeculation = true) {
        if (keySpeculation.hasPending) {
            val ready = if (nativeHasSession()) {
                keySpeculation.take(keycode, mask, speculationTag(appliedNeighbors, appliedTapSpatial, t9LeftContext))
            } else {
                keySpeculation.drop()
                null
            }
            KeySpeculationMeter.outcome.set(if (ready != null) "hit" else "miss")
            // 取用先算的结果才算这次修改：和照常处理一样先加版本号再读显示用的编码。
            if (ready != null) return@locked candidateRevision.incrementAndGet().let { withDisplayPreedit(ready) }
        }
        processKeyAndGetResult(keycode, mask)
    }

    /** Return the state after all deletion cleanup, with the revision that can actually be published. */
    internal fun deleteCompositionAndGetResult(): RimeProcessResult = locked { deleteCompositionKey() }

    private fun deleteCompositionKey(): RimeProcessResult = backspaceComposition(
        backspace = { processKeyAndGetResult(0xff08, 0) },
        clear = ::clearComposition,
        reread = { getProcessResult(it.processed) },
    )

    /** Called on the serial input executor; properties affect the next native query only. */
    internal fun setNeighborMap(encoded: String) = locked(keepSpeculation = true) {
        // 和先算时用的同一张表：属性没变，先算的结果仍然作数；换了表才撤掉。
        if (encoded != appliedNeighbors) settleSpeculation()
        nativeSetNeighborMap(encoded)
        appliedNeighbors = encoded
    }

    /** Called on the serial input executor; stateless per-key tap spatial evidence for the next query. */
    internal fun setTapSpatial(encoded: String) = locked(keepSpeculation = true) {
        if (encoded != appliedTapSpatial) settleSpeculation()
        nativeSetTapSpatial(encoded)
        appliedTapSpatial = encoded
    }

    /** 直接辅助码表（空数组表示关闭），由引擎通过 cyime_aux_auto 复用。 */
    internal fun setAuxAuto(table: ByteArray) = locked { nativeSetAuxAuto(table) }

    fun getProcessResult(processed: Boolean): RimeProcessResult {
        if (!isInitialized) return RimeProcessResult(false, "", "", "", emptyArray(), false, false, false)
        // 必须持 rimeLock：nativeGetProcessResult 内部 RimeGetContext → Menu::Prepare
        // 会惰性生成候选页（遍历 translations），与 t9FlushRimeInput（set_input → Reset，
        // 释放旧 translations）并发会导致悬空 → ScriptTranslation::Peek 空指针崩溃。
        // 部署/编译持锁期间拿不到锁直接返回空结果（不进 native），避免阻塞调用线程。
        return tryLocked(RimeProcessResult(false, "", "", "", emptyArray(), false, false, false)) {
            withDisplayPreedit(nativeGetProcessResult(processed))
        }
    }

    fun getCandidates(): Array<String> {
        return tryLocked(emptyArray()) {
            if (!nativeHasSession()) return@tryLocked emptyArray()
            nativeGetCandidates() ?: emptyArray()
        }
    }

    fun getCandidatesWithComments(): Array<RimeCandidate> {
        return tryLocked(emptyArray()) {
            if (!nativeHasSession()) return@tryLocked emptyArray()
            val rawCandidates = nativeGetCandidatesWithComments() ?: emptyArray()
            rawCandidates.map { pair ->
                RimeCandidate(
                    text = pair.getOrElse(0) { "" },
                    comment = pair.getOrElse(1) { "" }
                )
            }.toTypedArray()
        }
    }

    /**
     * 跨页获取整个候选列表（与引擎分页无关），供候选展开页本地分页使用。
     * @param maxCount 收集上限，防御超大列表
     */
    fun getAllCandidates(maxCount: Int = 500): Array<RimeCandidate> {
        return tryLocked(emptyArray()) {
            if (!nativeHasSession()) return@tryLocked emptyArray()
            val rawCandidates = nativeGetAllCandidates(maxCount) ?: emptyArray()
            rawCandidates.map { pair ->
                RimeCandidate(
                    text = pair.getOrElse(0) { "" },
                    comment = pair.getOrElse(1) { "" }
                )
            }.toTypedArray()
        }
    }

    /** Explicit Debug diagnostics only; never called by the keyboard render path. */
    internal fun inspectCandidates(limit: Int = 100): Array<Array<String>> = locked {
        check(com.kingzcheung.xime.BuildConfig.DEBUG)
        if (!nativeHasSession()) emptyArray() else nativeInspectCandidates(limit.coerceIn(0, 500))
    }
    private external fun nativeInspectCandidates(limit: Int): Array<Array<String>>

    internal fun conversionPreview(): String = locked { nativeConversionPreview() }
    internal fun highlightCandidate(index: Int): Boolean = locked { nativeHighlightCandidate(index) }
    private external fun nativeConversionPreview(): String
    private external fun nativeHighlightCandidate(index: Int): Boolean

    private var phraseReadings: Map<Pair<String, String>, String>? = null
    private var mergedEditReading: Pair<String, String>? = null

    private fun displayPreedit(input: String, preedit: String, candidates: Array<RimeCandidate>?): String {
        val top = candidates?.firstOrNull()
        val spelling = top?.comment.orEmpty()
        val schema = nativeGetCurrentSchema().orEmpty()
        val profile = com.kingzcheung.xime.settings.InputProfiles.describe(schema)
        if (profile.scheme == com.kingzcheung.xime.settings.InputScheme.STROKE)
            return if (strokeGlyphPreedit && !nativeIsAsciiMode()) strokeGlyphs(preedit) else preedit
        if (profile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9 &&
            profile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN &&
            top != null && input.isNotEmpty() && preedit == input && spelling == input && input.all { it in '2'..'9' }) {
            val readings = phraseReadings ?: com.kingzcheung.xime.settings.PersonalDictManager
                .t9PhraseReadings(File(userDataDir)).also { phraseReadings = it }
            readings[top.text to input]?.let { return it }
        }
        // A nine-key caret inside the code leaves the raw keys after it in Rime's preedit.
        t9CaretReading?.let { (code, reading) ->
            if (code == input && reading.isNotEmpty() && preedit != reading &&
                (nativePinyinEditSnapshot().getOrNull(1)?.toIntOrNull() ?: input.length) < input.length) return reading
        }
        if (doublePinyinKeysPreedit && com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(schema)) return t9DoublePinyinPreedit(input, preedit, spelling, schema)
        val encoding = com.kingzcheung.xime.settings.InputEncodingResolver.resolve(profile, schema)
        val groups = encoding.mergedSpec.groups
        if (nativeIsAsciiMode()) return preedit
        if (!encoding.hasMultiLetterKeys) {
            val saved = mergedEditReading ?: return preedit
            val snapshot = nativePinyinEditSnapshot()
            val confirmed = snapshot.getOrNull(2)?.toIntOrNull()?.coerceIn(0, input.length) ?: 0
            val caret = snapshot.getOrNull(1)?.toIntOrNull() ?: input.length
            if (saved.first != input || caret !in confirmed until input.length) {
                mergedEditReading = null
                return preedit
            }
            return restorePreeditTailSeparators(preedit, input, caret, confirmed, saved.second)
        }
        val snapshot = nativePinyinEditSnapshot()
        val rawConfirmed = snapshot.getOrNull(2)?.toIntOrNull()?.coerceIn(0, input.length) ?: 0
        val rawPrefix = snapshot.getOrNull(3).orEmpty()
        // 局部修改确认态由引擎把已确认段转为纯拼音 preedit（不再以汉字 prefix 开头）；
        // 此时不可再拼回 rawPrefix，否则会把已确认汉字硬贴到纯拼音前（如「我进抖音了qojundoutunle」）。
        val (confirmed, prefix) = resolveMergedPreeditPrefix(preedit, rawConfirmed, rawPrefix)
        // 14 键双拼的首选读音是全拼，换成这个方案的双拼键才能和合并编码一一对上。
        fun readingOf(comment: String) =
            if (profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN) doublePinyinReading(comment, schema) else comment
        val reading = readingOf(spelling)
        val caret = snapshot.getOrNull(1)?.toIntOrNull() ?: input.length
        // At an interior caret Rime translates the prefix and echoes its physical keys for the tail.
        if (mergedEditReading?.first != input || caret !in confirmed until input.length) mergedEditReading = null
        val editReading = mergedEditReading?.second
        val strictLowercase = encoding.protocol == com.kingzcheung.xime.settings.InputEncodingProtocol.UPPER_AMBIGUOUS &&
            encoding.mergedSpec.groups.all { it.first().uppercaseChar() in mergedSpellerAlphabet() }
        // 「双拼编码显示全拼」开着（11-21 他报：开了还是双拼字母）：合并键上的双拼也显示全拼；光标在编码中间改键时仍显示键。
        if (profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN && !doublePinyinKeysPreedit &&
            editReading == null && caret >= input.length) {
            mergedDoublePinyinFullPreedit(input.drop(confirmed), reading, spelling, groups, strictLowercase)?.let { return prefix + it }
        }
        if (editReading != null) return prefix + merged14Preedit(input.drop(confirmed), preedit.removePrefix(prefix), editReading, groups, strictLowercase)
        // 首选是英文词、混合词（B站）或没有读音的短语时，它的注释对不上合并键，以前就显示 Rime 的大写原码。
        // 依次试首选的读音、首选本身的英文字母、后面候选的读音，用第一个把每个键都对上的（用户 11-13「1.15.68 修的十四键又回来了」）。
        val readings = buildList {
            add(reading)
            top?.text?.takeIf { t -> t.isNotEmpty() && t.all { it in 'a'..'z' || it in 'A'..'Z' } }?.let { add(it.lowercase()) }
            candidates?.drop(1)?.take(MERGED14_READING_LOOKAHEAD)?.forEach { add(readingOf(it.comment)) }
        }
        return prefix + merged14PreeditFrom(input.drop(confirmed), preedit.removePrefix(prefix), readings, groups, strictLowercase)
    }

    /**
     * 「双拼编码显示全拼」关闭时显示双拼键：输入法服务按设置写入。
     * 双拼九键在这里把显示的读音换成双拼键（[t9DoublePinyinKeys]）；26 键由方案补丁清空编码显示规则，不经过这里。
     */
    @Volatile var doublePinyinKeysPreedit = false

    /**
     * 「笔画编码显示成 一丨丿丶乛」打开时由输入法服务写入。对上候选的那段由方案补丁换成笔画，
     * 没对上候选的那段 Rime 照原样给字母，这里一起换，整串不会一半字母一半笔画（11-18）。
     */
    @Volatile var strokeGlyphPreedit = true

    /** 已选定的中文原样留着，后面的数字按首选读音换成双拼键；换不了时照原来显示。 */
    private fun t9DoublePinyinPreedit(input: String, preedit: String, spelling: String, schema: String): String {
        val scheme = com.kingzcheung.xime.settings.DoublePinyinSchemes.find(schema) ?: return preedit
        if (nativeIsAsciiMode()) return preedit
        val snapshot = nativePinyinEditSnapshot()
        val rawConfirmed = snapshot.getOrNull(2)?.toIntOrNull()?.coerceIn(0, input.length) ?: 0
        val rawPrefix = snapshot.getOrNull(3).orEmpty()
        // 局部修改确认态由引擎把已确认段转为纯拼音 preedit（不再以汉字 prefix 开头）；
        // 此时不可再拼回 rawPrefix，否则会把已确认汉字硬贴到纯拼音前（如「我进抖音了qojundoutunle」）。
        val (confirmed, prefix) = resolveMergedPreeditPrefix(preedit, rawConfirmed, rawPrefix)
        if (!preedit.startsWith(prefix) || preedit.removePrefix(prefix).any { it.code > 0x7f }) return preedit
        return t9DoublePinyinKeys(input.drop(confirmed), spelling, scheme)?.let { prefix + it } ?: preedit
    }

    private fun withDisplayPreedit(result: RimeProcessResult): RimeProcessResult = result.copy(
        preeditText = displayPreedit(result.inputText, result.preeditText, result.candidates),
        engineRevision = candidateRevision.get()).also { noteCommit(it.committedText) }

    /** For destructive routing: null means busy/unavailable, never an empty composition. */
    internal fun compositionActiveForDeletion(): Boolean? {
        if (!isInitialized) return null
        // 只读探测：不撤回挂着的预计算，对外仍按按下前的编码判断是否在组词。
        return tryLocked<Boolean?>(null, keepSpeculation = true) {
            if (nativeIsMaintaining()) null
            else if (!nativeHasSession()) false
            else (keySpeculation.pendingBefore ?: nativeGetInput().orEmpty()).isNotEmpty() ||
                !nativeT9GetRemainingDigits().isNullOrEmpty()
        }
    }

    fun getInput(): String {
        return tryLocked("") {
            nativeGetInput() ?: ""
        }
    }

    /**
     * 批量查询当前 composition 全部信息。
     *
     * 一次 JNI 调用返回 input、preedit、committedText、candidates、分页和 ascii_mode，
     * 是 T9 路径 updateUI 的首选查询接口，可替代多次独立 JNI 调用。
     */
    fun getComposition(): RimeComposition {
        return tryLocked(RimeComposition("", "", "", emptyArray(), false, false, false)) {
            nativeGetComposition().let { result -> result.copy(preedit = displayPreedit(
                result.input, result.preedit, result.candidates), engineRevision = candidateRevision.get()) }
                .also { noteCommit(it.committedText) }
        }
    }

    fun selectCandidate(index: Int): Boolean {
        return tryMutating(false) {
            if (!nativeHasSession()) return@tryMutating false
            nativeSelectCandidate(index)
        }
    }

    /**
     * 按候选列表全局索引选词（跨页，与 getAllCandidates 遍历顺序一致）。
     * 候选展开页本地分页点选走此接口：本地页内索引 + 页偏移 = 全局索引。
     */
    fun selectCandidateByGlobalIndex(index: Int): Boolean {
        return tryMutating(false) {
            if (!nativeHasSession()) return@tryMutating false
            nativeSelectCandidateByGlobalIndex(index)
        }
    }

    /**
     * 删除当前页候选（长按候选栏删除自造词）。
     * 标准 C API delete_candidate_on_current_page：librime 对用户词典词条
     * 执行 tombstone 标记（UpdateEntry -1），键盘无关（T9/全键盘通用）。
     * @param index 当前页内的候选索引
     */
    fun deleteCandidateOnCurrentPage(index: Int): Boolean {
        return tryMutating(false) {
            if (!nativeHasSession()) return@tryMutating false
            nativeDeleteCandidateOnCurrentPage(index)
        }
    }

    /**
     * 按候选列表全局索引删除（跨页，与 getAllCandidates 遍历顺序一致），
     * 供候选展开页本地分页长按删除自造词。
     */
    fun deleteCandidateByGlobalIndex(index: Int): Boolean {
        return tryMutating(false) {
            if (!nativeHasSession()) return@tryMutating false
            nativeDeleteCandidateByGlobalIndex(index)
        }
    }

    fun pageDown(): Boolean {
        return tryMutating(false) {
            if (!nativeHasSession()) return@tryMutating false
            nativePageDown()
        }
    }

    fun pageUp(): Boolean {
        return tryMutating(false) {
            if (!nativeHasSession()) return@tryMutating false
            nativePageUp()
        }
    }

    fun hasNextPage(): Boolean {
        return tryLocked(false) {
            if (!nativeHasSession()) return@tryLocked false
            nativeHasNextPage()
        }
    }

    fun hasPrevPage(): Boolean {
        return tryLocked(false) {
            if (!nativeHasSession()) return@tryLocked false
            nativeHasPrevPage()
        }
    }

    fun commit(): String {
        return tryMutating("") {
            (nativeCommit() ?: "").also(::noteCommit)
        }
    }

    /** 用户取消输入从后台按键队列调用：等待引擎锁，不能把清空操作静默丢掉。 */
    internal fun clearQueuedComposition() = mutateLocked {
        if (nativeHasSession()) nativeClearComposition()
    }

    fun clearComposition() {
        if (!nativeHasSession()) return
        tryMutating(Unit) {
            nativeClearComposition()
        }
    }

    /**
     * Ends the composition from the input FIFO. T9 keeps its own digit buffer and segments beside
     * Rime's input, and after a partial choice it no longer resets them from an empty Rime input:
     * clearing only Rime brought the old digits back with the next key (至少 chosen from
     * zhishaoyao, Enter, then 64 showed zhi'qian'yao'ni). [t9] clears that state too.
     */
    internal fun endQueuedComposition(t9: Boolean) = mutateLocked {
        if (!nativeHasSession()) return@mutateLocked
        if (t9 && isInitialized) nativeT9ClearComposition(1)
        nativeClearComposition()
    }

    /**
     * 设置 RIME 引擎的输入字符串。
     *
     * 一次 JNI 调用完成整个输入设置，替代逐字符 processKey。
     * 调用后引擎会重新执行完整的处理管线（Speller → Segmentor → Translator）。
     * 支持分隔符 '，如 setInput("ji'he") 会告知 RIME 音节边界。
     *
     * @param input 拼音或数字字符串，如 "zhongguo" 或 "54482"
     * @return 是否设置成功
     */
    fun setInput(input: String): Boolean {
        if (!isInitialized) return false
        return tryMutating(false) {
            if (!nativeHasSession() && !createSession()) return@tryMutating false
            nativeSetInput(input)
        }
    }

    /** 强制重算当前未确认合成，供个人英文记忆/降权变更后立即刷新候选栏。 */
    fun refreshComposition(): Boolean {
        if (!isInitialized) return false
        return tryMutating(false) {
            if (!nativeHasSession() && !createSession()) return@tryMutating false
            nativeRefreshComposition().also { refreshed ->
                if (refreshed) candidateRevision.incrementAndGet()
            }
        }
    }

    internal fun saveClearUndo(): Boolean = locked {
        isInitialized && nativeHasSession() && !nativeIsAsciiMode() && nativeSaveClearUndo()
    }

    internal fun restoreClearUndo(expectedRevision: Long): RimeProcessResult? = locked {
        if (!isInitialized || !nativeHasSession() || candidateRevision.get() != expectedRevision || nativeIsAsciiMode()) return@locked null
        if (!nativeRestoreClearUndo()) return@locked null
        candidateRevision.incrementAndGet()
        withDisplayPreedit(nativeGetProcessResult(true))
    }

    internal fun discardClearUndo() = locked { nativeDiscardClearUndo() }
    private external fun nativeSaveClearUndo(): Boolean
    private external fun nativeRestoreClearUndo(): Boolean
    private external fun nativeDiscardClearUndo()

    /** Snapshot/apply run on the existing input FIFO, under one engine lock. */
    internal fun readPinyinEditSnapshot(): Array<String> = locked {
        if (nativeHasSession()) nativePinyinEditSnapshot().also { snapshot ->
            if (snapshot.size > 4) snapshot[4] = displayPreedit(snapshot[0], snapshot[4],
                nativeGetCandidatesWithComments()?.take(MERGED14_READING_LOOKAHEAD + 1)
                    ?.map { RimeCandidate(it.getOrElse(0) { "" }, it.getOrElse(1) { "" }) }?.toTypedArray())
        } else emptyArray()
    }

    /** A layout binding doesn't tell us whether the active processor owns a separate digit buffer. */
    internal fun readDeleteDragInput(schema: String): Pair<Array<String>, String>? = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining() || nativeIsAsciiMode() ||
            nativeGetCurrentSchema() != schema) return@locked null
        nativePinyinEditSnapshot() to nativeT9GetRemainingDigits().orEmpty()
    }

    /** Walk the raw nine-key tail with real keys so the next ordinary Backspace retains its undo history. */
    internal fun moveDeleteDragDigits(expected: String, target: String, schema: String, current: () -> Boolean): Boolean =
        mutateLocked {
            if (!current() || !nativeHasSession() || nativeIsAsciiMode() || nativeGetCurrentSchema() != schema ||
                nativeGetInput().orEmpty() != expected || nativeT9GetRemainingDigits().orEmpty() != expected ||
                !(expected.startsWith(target) || target.startsWith(expected))) return@mutateLocked false
            var length = expected.length
            while (length != target.length) {
                val key = if (length > target.length) { length--; 0xff08 } else target[length++].code
                if (!current() || !nativeProcessKey(key, 0)) return@mutateLocked false
                nativeT9FlushRimeInput()
            }
            nativeGetInput().orEmpty() == target && nativeT9GetRemainingDigits().orEmpty() == target
        }

    /** Queried only while the expanded reading rail is visible, off the UI thread. */
    internal fun readPinyinSyllableChoices(
        expectedRevision: Long,
        merged14: Boolean,
        isStillCurrent: () -> Boolean = { true },
    ): PinyinSyllableChoices? = readPinyinSyllableChoices(
        expectedRevision = expectedRevision,
        mergedSpec = if (merged14) com.kingzcheung.xime.settings.MergedKeySpec.BUILTIN_14 else null,
        isStillCurrent = isStillCurrent,
    )

    internal fun readPinyinSyllableChoices(
        expectedRevision: Long,
        mergedSpec: com.kingzcheung.xime.settings.MergedKeySpec?,
        isStillCurrent: () -> Boolean = { true },
    ): PinyinSyllableChoices? = locked {
        if (!isInitialized || !nativeHasSession() || !isStillCurrent() || nativeIsAsciiMode() ||
            candidateRevision.get() != expectedRevision) return@locked null
        val snapshot = nativePinyinEditSnapshot()
        val input = snapshot.getOrNull(0).orEmpty()
        val confirmed = snapshot.getOrNull(2)?.toIntOrNull() ?: return@locked null
        if (input.isEmpty() || confirmed !in 0..input.length) return@locked null
        val resolvedSpec = mergedSpec
            ?: com.kingzcheung.xime.settings.InputEncodingResolver.resolve(nativeGetCurrentSchema().orEmpty()).mergedSpec
        val activeMergedGroups = resolvedSpec.groups
        val group = if (activeMergedGroups.isNotEmpty())
            MergedLetterInput.singleKeyGroup(input, snapshot.getOrNull(1)?.toIntOrNull(), confirmed, activeMergedGroups)
                ?.takeIf { pair ->
                    val alphabet = mergedSpellerAlphabet()
                    pair.first().uppercaseChar() in alphabet && pair.all { it in alphabet }
                }
        else null
        val options = if (group == null) parsePinyinSyllableOptions(nativePinyinSyllableOptions(), input, confirmed)
            else emptyList()
        if (group == null && options.isEmpty()) return@locked null
        val chosenCount = if (group == null) nativePinyinSyllablesChosen() else 0
        PinyinSyllableChoices(0L, nativeGetCurrentSchema().orEmpty(), expectedRevision, input,
            confirmed, snapshot.getOrNull(3).orEmpty(), options, group,
            chosen = chosenCount,
            lastChosenPinyin = if (chosenCount > 0) nativeLastChosenPinyinSyllable()?.takeIf { it.isNotEmpty() } else null)
    }

    internal fun hasLockedPinyinSyllables(): Boolean = locked {
        isInitialized && nativeHasSession() && nativePinyinSyllablesChosen() > 0
    }

    /** Takes back the last chosen syllable; null when none is chosen or the choices are stale. */
    internal fun undoPinyinSyllable(owner: PinyinSyllableChoices,
        isStillCurrent: () -> Boolean = { true }): RimeProcessResult? = locked {
        if (!isInitialized || !nativeHasSession() || !isStillCurrent() || nativeIsAsciiMode() ||
            owner.letterGroup != null) return@locked null
        val before = nativePinyinEditSnapshot()
        if (!owner.matchesContext(nativeGetCurrentSchema().orEmpty(),
                before.getOrNull(0).orEmpty(), before.getOrNull(2)?.toIntOrNull() ?: -1,
                before.getOrNull(3).orEmpty())) return@locked null
        editPinyinAndReadState {
            if (!nativeUndoPinyinSyllable(owner.inputText, owner.schemaId)) return@editPinyinAndReadState false
            candidateRevision.incrementAndGet()
            true
        }
    }

    /** Native graph restriction handles shuangpin collisions and xian versus xi+an. */
    internal fun selectPinyinSyllable(owner: PinyinSyllableChoices, index: Int,
        isStillCurrent: () -> Boolean = { true }): RimeProcessResult? = locked {
        if (!isInitialized || !nativeHasSession() || !isStillCurrent() || nativeIsAsciiMode()) return@locked null
        val before = nativePinyinEditSnapshot()
        if (!owner.matchesContext(nativeGetCurrentSchema().orEmpty(),
                before.getOrNull(0).orEmpty(), before.getOrNull(2)?.toIntOrNull() ?: -1,
                before.getOrNull(3).orEmpty())) return@locked null
        val group = owner.letterGroup
        editPinyinAndReadState {
            if (group != null) {
                val activeMergedGroups = MergedLetterInput.activeGroupsFor(
                    com.kingzcheung.xime.settings.InputProfiles.describe(owner.schemaId).layout,
                    owner.schemaId,
                )
                if (MergedLetterInput.singleKeyGroup(owner.inputText, before.getOrNull(1)?.toIntOrNull(),
                        owner.protectedLength, activeMergedGroups) != group) return@editPinyinAndReadState false
                val letter = group.getOrNull(index)?.toString() ?: return@editPinyinAndReadState false
                if (letter == owner.inputText) return@editPinyinAndReadState true
                if (!nativeSetInput(letter)) return@editPinyinAndReadState false
            } else {
                val option = owner.options.getOrNull(index) ?: return@editPinyinAndReadState false
                if (!nativeSelectPinyinSyllable(owner.inputText, owner.schemaId, option.start, option.end,
                        option.syllableId)) return@editPinyinAndReadState false
            }
            candidateRevision.incrementAndGet()
            true
        }
    }

    internal fun applyPinyinEdit(expectedInput: String, newInput: String, caret: Int,
        protectedLength: Int = 0, protectedText: String = "", expectedSchema: String? = null,
        visibleReading: String? = null,
        isStillCurrent: () -> Boolean = { true },
    ): Boolean = mutateLocked {
        if (!nativeHasSession() || !isStillCurrent() || nativeIsAsciiMode() ||
            (expectedSchema != null && nativeGetCurrentSchema() != expectedSchema) ||
            nativeGetInput().orEmpty() != expectedInput) return@mutateLocked false
        val snapshot = nativePinyinEditSnapshot()
        if (snapshot.getOrNull(2)?.toIntOrNull() != protectedLength || snapshot.getOrNull(3).orEmpty() != protectedText) return@mutateLocked false
        // A cursor step must not rebuild unchanged code or discard confirmed segments.
        if (newInput != expectedInput && !nativeSetInput(newInput)) return@mutateLocked false
        nativeSetCaret(caret.coerceIn(0, newInput.length))
        mergedEditReading = visibleReading?.takeIf { caret < newInput.length }?.let { newInput to it }
        true
    }

    /**
     * Nine-key code caret after [keys] code keys: candidates then cover only the code before it,
     * as with full pinyin. Only the caret moves, so no ambiguous reading is locked; the reading of
     * the whole code is kept for display, since Rime shows the keys after the caret as digits.
     */
    internal fun placeT9CodeCaret(keys: Int, expectedInput: String? = null, expectedSchema: String? = null,
        isStillCurrent: () -> Boolean = { true },
    ): Boolean = mutateLocked {
        if (!nativeHasSession() || !isStillCurrent() || nativeIsAsciiMode() ||
            (expectedSchema != null && nativeGetCurrentSchema() != expectedSchema)) return@mutateLocked false
        val input = nativeGetInput().orEmpty()
        if (expectedInput != null && input != expectedInput) return@mutateLocked false
        val snapshot = nativePinyinEditSnapshot()
        val caret = snapshot.getOrNull(1)?.toIntOrNull() ?: input.length
        if (caret >= input.length) t9CaretReading = input to snapshot.getOrNull(4).orEmpty()
        val target = offsetAfterCodeKeys(input, keys)
        if (target != caret) {
            candidateRevision.incrementAndGet()
            nativeSetCaret(target)
        }
        true
    }

    /** Keys left before the code caret after a partial nine-key choice; -1 when it is at the end. */
    @Volatile private var t9CaretKeysAfterChoice = -1

    /** After the remaining keys of a partial choice are set, put back the caret the choice did not reach. */
    internal fun restoreT9CaretAfterChoice(remaining: String) {
        val keys = t9CaretKeysAfterChoice
        val reading = t9ReadingAfterChoice
        t9CaretKeysAfterChoice = -1
        t9ReadingAfterChoice = ""
        if (keys > 0 && keys < codeKeysBefore(remaining, remaining.length) && placeT9CodeCaret(keys, remaining) &&
            reading.count { it != ' ' && it != '\'' } == codeKeysBefore(remaining, remaining.length))
            t9CaretReading = remaining to reading
    }

    @Volatile private var t9ReadingAfterChoice = ""

    /** Whole-code reading of the nine-key code whose caret [placeT9CodeCaret] moved. */
    @Volatile private var t9CaretReading: Pair<String, String>? = null

    /** 实体键盘左右键：编码内移动一个字母；已在该方向的尽头时返回 null，不绕回。 */
    internal fun moveCompositionCaret(delta: Int): RimeProcessResult? = editPinyinAndReadState {
        if (!isInitialized || !nativeHasSession() || nativeIsAsciiMode()) return@editPinyinAndReadState false
        val snapshot = nativePinyinEditSnapshot()
        val target = compositionCaretStep(snapshot.getOrNull(0).orEmpty(),
            snapshot.getOrNull(1)?.toIntOrNull() ?: return@editPinyinAndReadState false,
            snapshot.getOrNull(2)?.toIntOrNull() ?: 0, delta) ?: return@editPinyinAndReadState false
        candidateRevision.incrementAndGet()
        nativeSetCaret(target)
        true
    }

    /** The editor changes composition only: snapshot it in the same lock, never consume a commit. */
    internal fun editPinyinAndReadState(apply: () -> Boolean): RimeProcessResult? = locked {
        if (!apply()) return@locked null
        // Use nativeGetComposition() (never consumes commit) so learned & correction marks survive syllable selection/undo/caret moves.
        val composition = nativeGetComposition()
        val candidates = composition.candidates
        RimeProcessResult(
            processed = true,
            committedText = "",
            inputText = composition.input,
            preeditText = displayPreedit(composition.input, composition.preedit, candidates),
            candidates = candidates,
            isAsciiMode = composition.isAsciiMode,
            hasNextPage = composition.hasNextPage,
            hasPrevPage = composition.hasPrevPage,
            engineRevision = candidateRevision.get(),
        )
    }

    /** Rebuild both the nine-key buffer and undo model; setInput alone leaves stale digits. */
    internal fun applyT9PinyinEdit(expectedInput: String, input: String, expectedRemainingDigits: String? = null,
        expectedSchema: String? = null, isStillCurrent: () -> Boolean = { true },
    ): Boolean = mutateLocked {
        if (!nativeHasSession() || !isStillCurrent() || nativeIsAsciiMode() ||
            (expectedSchema != null && nativeGetCurrentSchema() != expectedSchema) ||
            nativeGetInput().orEmpty() != expectedInput) return@mutateLocked false
        if (expectedRemainingDigits != null && nativeT9GetRemainingDigits().orEmpty() != expectedRemainingDigits) return@mutateLocked false
        if (!nativeT9ReplaceEditableSuffix(input)) return@mutateLocked false
        nativeT9FlushRimeInput()
        true
    }

    private external fun nativeT9ReplaceEditableSuffix(input: String): Boolean

    private external fun nativePinyinEditSnapshot(): Array<String>
    private external fun nativePinyinSyllableOptions(): Array<String>
    private external fun nativeSelectPinyinSyllable(expectedInput: String, expectedSchema: String,
        start: Int, end: Int, syllableId: Int): Boolean
    private external fun nativePinyinSyllablesChosen(): Int
    private external fun nativeLastChosenPinyinSyllable(): String?
    private external fun nativeUndoPinyinSyllable(expectedInput: String, expectedSchema: String): Boolean
    private external fun nativeSetCaret(caret: Int)

    // English stays half-width even after restoring full_shape from a Chinese schema.
    // Called under the engine lock; deliberate Chinese full-width input is unchanged.
    private fun enforceAsciiWidth() {
        if (nativeIsAsciiMode() && nativeGetOption("full_shape")) nativeSetOption("full_shape", false)
    }

    fun toggleAsciiMode(): Boolean {
        // 用户显式切换操作：阻塞等待锁（部署/维护持锁时排队，完成后自动切换），
        // 不静默失败；调用方保证不在主线程执行（ImeKeyRouter 的 key-process 线程）。
        return mutateLocked {
            if (!nativeHasSession() && !createSession()) return@mutateLocked false
            nativeToggleAsciiMode().also { enforceAsciiWidth() }
        }
    }

    fun isAsciiMode(): Boolean {
        // 中英状态不随先算的字母变：不撤先算的键。
        return tryLocked(false, keepSpeculation = true) {
            if (!nativeHasSession() && !createSession()) return@tryLocked false
            nativeIsAsciiMode()
        }
    }

    @androidx.annotation.WorkerThread
    fun setOption(option: String, value: Boolean): Boolean = mutateLocked {
        if (!isInitialized || !nativeHasSession()) return@mutateLocked false
        nativeSetOption(option, value)
        true
    }

    /** 无痕：引擎不从上屏学习；会话重建后由原生层自动补设。 */
    fun setIncognito(on: Boolean) = locked {
        learningOff = on
        nativeSetIncognito(on)
    }

    @Volatile private var learningOff = false

    /** 最近一次上屏，供「删掉刚上屏的词不学习」判断（见 [RejectedCommit]）。 */
    internal val rejectedCommit = RejectedCommit()

    /** 每段 Rime 上屏文字只从原生层取出一次，在这里记下；没有上屏时不动。 */
    private fun noteCommit(text: String) {
        if (text.isEmpty()) return
        rejectedCommit.committed(text, learned = !learningOff)
        // 手选上屏了挪下去的整句：回到原位。无痕模式不写盘。
        if (!learningOff && userDataDir.isNotEmpty()) {
            runCatching {
                com.kingzcheung.xime.settings.SentenceBlockList.unblockCommitted(java.io.File(userDataDir), text)
            }
        }
    }

    fun getOption(option: String): Boolean = tryLocked(false) {
        if (!isInitialized || !nativeHasSession()) return@tryLocked false
        nativeGetOption(option)
    }

    fun setPageSize(schemaId: String, pageSize: Int): Boolean {
        // onStartInput may run while the worker is switching/deploying a schema.
        // Do not mutate shared native configuration concurrently or block the UI on deployment.
        return tryMutating(false) {
            if (isInitialized && !nativeIsMaintaining()) {
                nativeSetPageSize(schemaId, pageSize)
                true
            } else {
                false
            }
        }
    }

    /**
     * 换方案成功后通知（锁已放开，在调用 switchSchema 的线程上）。服务拿它在键盘开着换到九键时补读词组模型；
     * 只放一个，服务创建时设、销毁时清。
     */
    @Volatile var onSchemaSwitched: ((String) -> Unit)? = null

    fun switchSchema(schemaId: String): Boolean {
        // 部署/全量编译进行中（30s+）不阻塞等待：直接返回 false，避免主线程
        // onStartInput/selectSchema 等路径 ANR。部署完成后的 initRimeEngine
        // 流程会重新切换方案。非部署场景保持阻塞锁语义，保证切换可靠。
        if (isMaintaining()) {
            FileLogger.w(TAG, "switchSchema($schemaId) skipped: deployment in progress")
            return false
        }
        val switched = switchSchemaLocked(schemaId)
        if (switched) runCatching { onSchemaSwitched?.invoke(schemaId) }
        return switched
    }

    private fun switchSchemaLocked(schemaId: String): Boolean {
        mutateLocked {
            if (!nativeHasSession()) {
                FileLogger.w(TAG, "switchSchema($schemaId) failed: no rime session")
                return false
            }
            // 在切换方案前，确保 T9 方案的 schema 补丁已注入
            // 这会在 user_data_dir 中创建 {schemaId}.custom.yaml 文件，
            // RIME 引擎加载方案时会自动应用 custom.yaml 中的 patch 补丁
            nativeEnsureT9SchemaPatches(schemaId)
            phraseReadings = null
            mergedEditReading = null
            val switched = nativeSwitchSchema(schemaId)
            mergedAlphabet = null
            mergedSelectKeys = null
            auxCode = null
            if (switched) schemaAppliedGeneration = sessionGeneration.get()
            if (switched) mergedSpellerAlphabet()
            // 九键的上文只有九键键盘会更新（每次开始组词时重设）。换到别的布局后它还留在引擎里，
            // 14 键停手后拼整句会把九键最后上屏的那句当成上文。换方案就清掉，九键下次开始组词会重新设。
            if (switched && t9LeftContext != null) {
                t9LeftContext = null
                nativeSetT9LeftContext(null)
            }
            if (!switched) {
                // 常见于方案未部署（不在 schema_list，如老版本升级残留）：
                // 留证便于反馈日志定位（用户症状：键盘已切换但按键无候选）
                FileLogger.w(TAG, "switchSchema($schemaId) failed: schema not available, current=${getCurrentSchema()}")
            }
            return switched
        }
    }

    /**
     * Re-selects the current schema so its translators re-read phrase files saved since: an open
     * session never sees a phrase added to custom_phrase.txt (host engine probe, 2026-10-23).
     * Input FIFO only; any unfinished composition is dropped, like a schema switch.
     */
    internal fun reloadQueuedSchema(): Boolean = mutateLocked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@mutateLocked false
        val current = nativeGetCurrentSchema().orEmpty()
        mergedAlphabet = null
        mergedSelectKeys = null
        auxCode = null
        phraseReadings = null
        mergedEditReading = null
        (current.isNotEmpty() && nativeSwitchSchema(current)).also {
            if (it) {
                schemaAppliedGeneration = sessionGeneration.get()
                mergedSpellerAlphabet()
            }
        }
    }

    fun startMaintenance(full: Boolean): Boolean {
        if (!isInitialized) return false
        mutateLocked {
            sessionReplaced()
            return nativeStartMaintenance(full)
        }
    }

    fun deploy(): Boolean {
        if (!isInitialized) return false
        mutateLocked {
            // 部署前确保 T9 补丁（含个人词库 packs 确定性名）已写入，
            // 部署时 librime 才会编译对应的 user_<schemaId>.table.bin。
            // 幂等：补丁已就位时 native 侧直接 skip，开销极小。
            ensureT9SchemaPatchesForDeployedSchemas(userDataDir)
            nativeClearT9ModelCache()
            try { return nativeDeploy() } finally { sessionReplaced() }
        }
    }

    /**
     * 增量维护部署：librime 根据文件时间戳只编译变更的 schema/dict，
     * 避免配置小幅变化（如 custom.yaml 补丁）触发 60MB 词库全量重编译。
     * 与 [deploy] 一样持 rimeLock 并等待维护完成，保证维护期间其他
     * native 调用不会并发进入引擎。
     */
    fun deployIncremental(): Boolean {
        if (!isInitialized) return false
        mutateLocked {
            ensureT9SchemaPatchesForDeployedSchemas(userDataDir)
            nativeClearT9ModelCache()
            // 先关掉会话再维护：会话开着时 librime 按缓存里的旧方案列表编译，刚打开的方案这一遍编不进去（11-15 首道双拼）。
            nativeReleaseSessionForMaintenance()
            if (!nativeStartMaintenance(false)) {
                FileLogger.w(TAG, "deployIncremental: startMaintenance returned false, falling back to full deploy")
                try { nativeReloadSessionAfterMaintenance() } finally { sessionReplaced() }
                return false
            }
            // A slow native worker still owns build/. Wait before reloading or falling back.
            nativeJoinMaintenance()
            // 维护完成后更新 last_build_time，避免下次启动增量检测误判需重编译
            nativeUpdateLastBuildTime()
            // Existing sessions retain compiled ConfigData through strong references.
            // New files alone do not refresh their translators or candidate caches.
            try { return nativeReloadSessionAfterMaintenance() } finally { sessionReplaced() }
        }
    }

    /**
     * 只启停了方案时的快路（[RimeConfigHelper.ensureDeployment] 判定其他部署输入都没变）：不进维护状态，
     * 只重编方案列表和 [added] 这几个新开的方案，不再把每个方案的词典都读一遍（11-23 平板：慢路 19–21 秒）。
     * 和 [deployIncremental] 一样持锁、先关会话后重开；返回 false 时调用方走原来的维护部署。
     */
    fun deploySchemaListChange(added: List<String>): Boolean {
        if (!isInitialized) return false
        mutateLocked {
            ensureT9SchemaPatchesForDeployedSchemas(userDataDir)
            try {
                val done = nativeDeploySchemaListChange(added.toTypedArray())
                if (done) nativeUpdateLastBuildTime()
                return done
            } finally { sessionReplaced() }
        }
    }

    /** Read only the active translator's codes, keeping pronunciation dictionaries out of shape-code hints. */
    internal fun currentSchemeCodes(schema: String, candidates: List<String>): List<String> {
        if (!isInitialized) return emptyList()
        return locked {
            if (!nativeHasSession() || schema != nativeGetCurrentSchema()) emptyList()
            else candidates.map { nativeLookupText(it, true) }
        }
    }

    fun lookupText(text: String): String {
        if (!isInitialized || text.isEmpty()) return ""
        return tryLocked("") {
            if (!nativeHasSession()) return@tryLocked ""
            nativeLookupText(text, false)
        }
    }

    @Volatile private var traditionalConfig: String? = null
    @Volatile private var simplifiedConfig: String? = null

    private fun openccConfig(name: String): String? = listOf(userDataDir, sharedDataDir).filter { it.isNotEmpty() }
        .map { File(it, "opencc/$name") }.firstOrNull { it.isFile }?.path

    /**
     * 简体转台湾正体，给语音这类不经 Rime 候选的文字用：和方案 traditionalization 是同一份 opencc/cyime_s2tw.json，
     * 跟打字出的字一致。不碰 Rime 会话、不拿 rimeLock（部署中也能转）；表还没装好或转换失败时原样返回。
     */
    fun toTraditional(text: String): String {
        if (text.isEmpty()) return text
        val config = traditionalConfig ?: openccConfig("cyime_s2tw.json")?.also { traditionalConfig = it } ?: return text
        return runCatching { nativeOpenccConvert(config, text) }.getOrNull() ?: text
    }

    /**
     * 繁体转简体（opencc/cyime_t2s.json，仓颉、注音转简体用的同一份）：繁体输出时联想拿上文去查简体联想表、
     * 个人学习也记成简体。其余同 [toTraditional]。
     */
    fun toSimplified(text: String): String {
        if (text.isEmpty()) return text
        val config = simplifiedConfig ?: openccConfig("cyime_t2s.json")?.also { simplifiedConfig = it } ?: return text
        return runCatching { nativeOpenccConvert(config, text) }.getOrNull() ?: text
    }

    /**
     * 上次读到的方案列表和当时的会话代号。librime 的 get_schema_list 每次都把列表里每个方案的配置重新读一遍，
     * 部署、维护、重建会话都会换会话代号，代号没变列表就没变。
     */
    @Volatile private var schemaListCache: Pair<Long, Array<String>>? = null

    /** 当前引擎会话代次（部署、维护、重建会话递增），供上层跳过同方案重复配置写入。 */
    internal fun currentSessionGeneration(): Long = sessionGeneration.get()

    fun getAvailableSchemas(): Array<String> {
        if (!isInitialized) return emptyArray()
        val generation = sessionGeneration.get()
        schemaListCache?.let { (cachedAt, list) ->
            if (cachedAt == generation) return list.copyOf()
        }
        return tryLocked(schemaListCache?.second?.copyOf() ?: emptyArray()) {
            if (!isInitialized) return@tryLocked emptyArray()
            if (nativeIsMaintaining()) {
                schemaListCache = null
                return@tryLocked nativeGetAvailableSchemas() ?: emptyArray()
            }
            val currentGen = sessionGeneration.get()
            schemaListCache?.let { (cachedAt, list) -> if (cachedAt == currentGen) return@tryLocked list.copyOf() }
            val list = nativeGetAvailableSchemas() ?: emptyArray()
            if (list.isNotEmpty() && !nativeIsMaintaining() && currentGen == sessionGeneration.get()) {
                schemaListCache = currentGen to list.copyOf()
            }
            list
        }
    }

    /** 读取方案配置字符串项（librime 解析，含 custom.yaml patch 合并后的最终值）。 */
    fun getSchemaString(schemaId: String, key: String): String? = tryLocked(null) {
        if (!isInitialized) return@tryLocked null
        nativeGetSchemaString(schemaId, key)
    }

    /** 读取方案配置列表项（librime 解析，含 custom.yaml patch 合并后的最终值）。 */
    fun getSchemaList(schemaId: String, key: String): List<String> = tryLocked(emptyList()) {
        if (!isInitialized) return@tryLocked emptyList()
        nativeGetSchemaList(schemaId, key)?.toList() ?: emptyList()
    }

    /** 读取方案自带 translator.packs 中声明的个人词库名。 */
    fun getSchemaPacks(schemaId: String): List<String> =
        getSchemaList(schemaId, "translator/packs")

    /**
     * 当前方案打字时按页读取的文件：主词库、个人词库包、音节表和词组模型。
     * 只列出存在的文件；先找用户目录的部署结果，没有再找共享目录。
     */
    fun prefetchCandidates(schemaId: String): List<String> {
        if (!isInitialized || schemaId.isEmpty()) return emptyList()
        // Skipped while the engine is busy (typing, deploying): the next keyboard show tries again.
        var usesModel = false
        val names = tryLocked(emptyList<String>()) {
            val dicts = listOfNotNull(getSchemaDictionary(schemaId)) + getSchemaPacks(schemaId)
            val prism = getSchemaString(schemaId, "translator/prism") ?: schemaId
            // 词组模型只给配了 t9/ngram_model 的方案（rime_ice、九键、14 键、注音等）。
            usesModel = !getSchemaString(schemaId, "t9/ngram_model").isNullOrEmpty()
            val companionDicts = listOfNotNull(
                getSchemaString(schemaId, "melt_eng/dictionary"),
                getSchemaString(schemaId, "cn_en/dictionary"),
            )
            // Most valuable first: every key reads the syllable prism and the main table, then companion English/mixed tables.
            (listOf("$prism.prism.bin") + dicts.map { "$it.table.bin" } +
                companionDicts.flatMap { listOf("$it.prism.bin", "$it.table.bin") })
                .distinct()
        }
        val files = names.mapNotNull { name ->
            listOf(userDataDir, sharedDataDir).filter { it.isNotEmpty() }
                .map { java.io.File(it, "build/$name") }.firstOrNull { it.isFile }?.path
        }
        val model = java.io.File(userDataDir, "t9_ngram.lm").takeIf { usesModel && userDataDir.isNotEmpty() && it.isFile }
        return (files + listOfNotNull(model?.path)).distinct()
    }

    /**
     * 当前方案不用九键词组模型（26 键全拼等）时，把模型已读进本进程的页放掉：九键打过字再换回 26 键，
     * 这些页（平板实测十几 MB，打得多可到上百 MB）一直算在输入法头上。文件页还在系统缓存，再用九键时取回。
     * 引擎正忙就跳过，下次收起再试。在 IO 线程调用。
     */
    @androidx.annotation.WorkerThread
    fun releaseT9ModelIfUnused(schemaId: String) {
        if (!isInitialized || schemaId.isEmpty()) return
        val usesModel = tryLocked(true) { !getSchemaString(schemaId, "t9/ngram_model").isNullOrEmpty() }
        if (!usesModel) nativeReleaseT9ModelPages()
    }

    /** 词组模型安装、切换或删除后清掉原生层路径和 mmap 缓存，无需重启进程，下次按键即重新加载。 */
    fun clearT9ModelCache() {
        if (!isInitialized) return
        runCatching { nativeClearT9ModelCache() }
    }

    /** 抽查文件在内存里的比例（每 [stride] 页查一页），0~1；打不开为 -1。在 IO 线程调用。 */
    @androidx.annotation.WorkerThread
    fun residentFraction(path: String, stride: Int = 64): Float = nativeResidentFraction(path, stride)

    /** 把文件中还不在内存的页交给内核异步读入；返回请求读入的 KB 数，打不开为 -1。在 IO 线程调用。 */
    @androidx.annotation.WorkerThread
    fun prefetchFile(path: String): Long = nativePrefetchFile(path)

    /** 读取方案 translator.dictionary 主词典名。 */
    fun getSchemaDictionary(schemaId: String): String? =
        getSchemaString(schemaId, "translator/dictionary")

    /** 读取方案 engine/translators 翻译器列表。 */
    fun getSchemaTranslators(schemaId: String): List<String> =
        getSchemaList(schemaId, "engine/translators")

    /** 方案是否有 speller.algebra（固定音节表/自动造词规则）。 */
    fun hasSpellerAlgebra(schemaId: String): Boolean =
        getSchemaList(schemaId, "speller/algebra").isNotEmpty()

    /** 读取方案 custom_phrase.user_dict（自定义短语词典名）。 */
    fun getCustomPhraseDictName(schemaId: String): String? =
        getSchemaString(schemaId, "custom_phrase/user_dict")

    // ── user.yaml 用户状态 ──

    private val userConfigWriter = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "rime-user-config").apply { isDaemon = true }
    }

    private fun isOnMainThread(): Boolean = runCatching {
        val main = android.os.Looper.getMainLooper()
        main != null && android.os.Looper.myLooper() == main
    }.getOrDefault(false)

    /** 读取 user.yaml 用户状态字符串（如 var/previously_selected_schema）。 */
    fun getUserConfigString(key: String): String? = tryLocked(null) {
        if (!isInitialized || nativeIsMaintaining()) return@tryLocked null
        nativeGetUserConfigString(key)
    }

    /** 读取 user.yaml 用户状态布尔值（如 var/option/ascii_mode）。 */
    fun getUserConfigBool(key: String): Boolean = tryLocked(false) {
        if (!isInitialized || nativeIsMaintaining()) return@tryLocked false
        nativeGetUserConfigBool(key)
    }

    /** 写 user.yaml 用户状态字符串（auto_save，自动落盘）；主线程调用自动切后台串行持锁写入，防止阻塞或并发破坏。 */
    fun setUserConfigString(key: String, value: String) {
        if (!isInitialized) return
        val write = {
            locked {
                if (isInitialized && !nativeIsMaintaining()) {
                    nativeSetUserConfigString(key, value)
                }
            }
        }
        if (isOnMainThread()) {
            userConfigWriter.execute { runCatching(write) }
        } else {
            write()
        }
    }

    /** 写 user.yaml 用户状态布尔值（auto_save，自动落盘）；主线程调用自动切后台串行持锁写入，防止阻塞或并发破坏。 */
    fun setUserConfigBool(key: String, value: Boolean) {
        if (!isInitialized) return
        val write = {
            locked {
                if (isInitialized && !nativeIsMaintaining()) {
                    nativeSetUserConfigBool(key, value)
                }
            }
        }
        if (isOnMainThread()) {
            userConfigWriter.execute { runCatching(write) }
        } else {
            write()
        }
    }

    /** 运行时切换 JNI verbose 日志（仅 Debug 构建生效，Release 为空操作）。 */
    fun setVerboseLogging(enabled: Boolean) {
        locked {
            nativeSetVerboseLogging(enabled)
        }
    }

    fun destroy() {
        if (isInitialized) {
            mutateLocked {
                nativeDestroy()
                sessionReplaced()
                isInitialized = false
            }
        }
    }

    /** Explicit restore only: never overwrite an open LevelDB or discard an active composition. */
    internal fun restoreUserData(restore: () -> Result<Unit>): Result<Unit> = locked {
        if (isInitialized && (nativeIsMaintaining() || nativeGetInput().orEmpty().isNotEmpty())) {
            return@locked Result.failure(IllegalStateException("请先结束当前输入，等待词库准备完成后再恢复"))
        }
        val restart = isInitialized
        if (restart) {
            notifyDeploymentStatus(true, "正在恢复备份…")
            nativeDestroy()
            sessionReplaced()
            isInitialized = false
            candidateRevision.incrementAndGet()
        }
        try { restore() }
        finally {
            if (restart) initialize(userDataDir, sharedDataDir)
        }
    }

    /** 备份个人词库文件期间持有引擎互斥锁，避免与活跃提交或后台维护并发读写 .userdb。 */
    internal fun <T> withPersonalBackupLock(block: () -> T): T = locked {
        if (isInitialized && nativeIsMaintaining()) {
            throw IllegalStateException("词库正在更新，请等待完成后再备份")
        }
        block()
    }

    // ═══════════════════════════════════════════════════════════
    // T9 Processor 公共 API
    // ═══════════════════════════════════════════════════════════

    /**
     * 右选候选：根据候选拼音注释、候选文本与文本长度执行右侧选词（消费计算）。
     * 委托给 T9RightCommitHandler 三层消费算法，判断 full/partial commit。
     * 调频不在此进行——由 Kotlin 在 full commit 上屏后经 [t9Memorize] 单独调用。
     * @param pinyin 候选词的拼音注释（如 "li hua"）
     * @param text 候选词文本（如 "丽华"）；用于 (comment, text) 双条件精确定位，
     *   避免同注释歧义（如 几股/击鼓 均 "ji gu"）时捕获他词的调频码
     * @param textLength 候选词字数（如 "丽华" 为 2）
     */
    fun t9SelectCandidate(pinyin: String, text: String?, textLength: Int): Boolean {
        if (!isInitialized) return false
        return tryMutating(false) {
            if (!nativeHasSession() && !createSession()) return@tryMutating false
            nativeT9SelectCandidate(pinyin, text?.let(::learnedText), textLength)
        }
    }

    /** 用户词典写入/回滚公共实现：memorize=true → commits=+1；false → commits=-1。 */
    private fun t9DictOp(text: String, pinyin: String, memorize: Boolean): Boolean {
        if (!isInitialized || text.isEmpty() || pinyin.isEmpty()) return false
        return tryMutating(false) {
            if (!nativeHasSession() && !createSession()) return@tryMutating false
            val learned = learnedText(text)
            if (memorize) nativeT9Memorize(learned, pinyin) else nativeT9Forget(learned, pinyin)
        }
    }

    /**
     * 用户词典调频写入：在 full commit（含 partial 拼接）上屏后调用，
     * text 为上屏完整文本，pinyin 为空格分隔的拼音音节串（如 "ji hu a"）。
     * C++ 构造 RIME 原生 DictEntry 写入（key 由 RIME 生成）。
     */
    fun t9Memorize(text: String, pinyin: String): Boolean = t9DictOp(text, pinyin, true)

    /** Learn exactly the selected native syllable codes; never infer them from display comments. */
    fun t9MemorizeSelection(text: String): Boolean = tryMutating(false) {
        // 繁体输出时按简体写进词库（#698）；记下的上屏仍是显示的字，退格时才对得上输入框。
        nativeT9Memorize(learnedText(text), "").also { if (it) noteCommit(text) }
    }

    /** 开着「繁体输出」且词库为简体时为 true（#698）：九键选词/学词先转回简体对齐底表，避免把繁体写死进用户词库。 */
    @Volatile var learnAsSimplified: Boolean = false

    /** 写进、减去用户词库的字：繁体输出时转回简体，其他时候原样。 */
    internal fun learnedText(text: String): String = resolveLearnedText(text, learnAsSimplified, ::toSimplified)

    /** 用户词典调频回滚（undo 联动）：撤销 right commit 段时调用，commits=-1。 */
    fun t9Forget(text: String, pinyin: String): Boolean = t9DictOp(text, pinyin, false)

    // Native 方法声明
    private external fun nativeInitialize(userDataDir: String, sharedDataDir: String, distributionVersion: String)
    private external fun nativeSetVerboseLogging(enabled: Boolean)
    private external fun nativeCreateSession(): Boolean
    private external fun nativeHasSession(): Boolean
    private external fun nativeIsMaintaining(): Boolean
    private external fun nativePrefetchFile(path: String): Long
    private external fun nativeResidentFraction(path: String, stride: Int): Float
    fun setProcProfileEnabled(enabled: Boolean) {
        if (isInitialized) nativeSetProcProfileEnabled(enabled)
    }

    /** 仅在调用方刚完成 processQueuedKeyAndGetResult 的同一后台线程上无锁读取。 */
    fun getLastProcBreakdown(): LongArray? = if (isInitialized) nativeGetLastProcBreakdown() else null

    private external fun nativeReleaseT9ModelPages()
    private external fun nativeSetProcProfileEnabled(enabled: Boolean)
    private external fun nativeGetLastProcBreakdown(): LongArray?
    private external fun nativeClearT9ModelCache()
    private external fun nativeGetCurrentSchema(): String?
    private external fun nativeProcessKey(keycode: Int, mask: Int): Boolean
    private external fun nativeProcessKeyAndGetResult(keycode: Int, mask: Int): RimeProcessResult
    private external fun nativeGetProcessResult(processed: Boolean): RimeProcessResult
    private external fun nativeGetCandidates(): Array<String>?
    private external fun nativeGetCandidatesWithComments(): Array<Array<String>>?
    private external fun nativeGetAllCandidates(maxCount: Int): Array<Array<String>>?
    private external fun nativeGetInput(): String?
    private external fun nativeGetComposition(): RimeComposition
    private external fun nativeSelectCandidate(index: Int): Boolean
    private external fun nativeSelectCandidateByGlobalIndex(index: Int): Boolean
    private external fun nativeDeleteCandidateOnCurrentPage(index: Int): Boolean
    private external fun nativeDeleteCandidateByGlobalIndex(index: Int): Boolean
    private external fun nativeForgetCandidate(index: Int, global: Boolean): Int
    private external fun nativeCandidatePinState(text: String): Int
    private external fun nativeSetCandidatePinned(text: String, pinned: Boolean): Boolean
    private external fun nativeCandidatePinInfo(text: String): IntArray?
    private external fun nativeSetCandidatePinnedAt(text: String, place: Int): Boolean
    private external fun nativePinCode(code: String, text: String, place: Int): Boolean
    private external fun nativeUnpinCode(code: String, text: String): Boolean
    private external fun nativeListPins(): Array<String>
    private external fun nativeRestoreSuppressedCandidate(text: String): Boolean
    private external fun nativeGetSuppressedCandidates(): Array<String>
    private external fun nativeGetHiddenCandidates(): Array<String>
    private external fun nativeRestoreHiddenCandidate(text: String): Boolean
    private external fun nativeDemoteZhCandidate(text: String): Boolean
    private external fun nativeUndemoteZhCandidate(text: String): Boolean
    private external fun nativeT9ScoringStatus(): String
    private external fun nativePageDown(): Boolean
    private external fun nativePageUp(): Boolean
    private external fun nativeHasNextPage(): Boolean
    private external fun nativeHasPrevPage(): Boolean
    private external fun nativeCommit(): String?
    private external fun nativeClearComposition()
    private external fun nativeSetInput(input: String): Boolean
    private external fun nativeRefreshComposition(): Boolean
    private external fun nativeToggleAsciiMode(): Boolean
    private external fun nativeIsAsciiMode(): Boolean
    private external fun nativeSetOption(option: String, value: Boolean)
    private external fun nativeSetNeighborMap(encoded: String)
    private external fun nativeSetTapSpatial(encoded: String)
    private external fun nativeSetAuxAuto(table: ByteArray)
    private external fun nativeSetT9LeftContext(text: String?)
    private external fun nativeGetOption(option: String): Boolean
    private external fun nativeSwitchSchema(schemaId: String): Boolean
    private external fun nativeEnsureT9SchemaPatches(schemaId: String): Boolean

    /**
     * 部署后主动触发：遍历已部署 schema 目录，对每个方案调用 nativeEnsureT9SchemaPatches。
     * native 内部 Phase 1 会判定并跳过非 T9 方案（幂等无害）；
     * 未启用方案仅写 custom.yaml 无副作用（后续切换到它时即生效）。
     *
     * 注意：此处【不】触发部署。历史上曾根据 native 返回值（词库未编译）在此调用
     * nativeDeploy，导致 initialize 的 initLock 内同步执行大部署，与引擎初始化/
     * 首次部署时序冲突引发 SIGSEGV（新装引导页场景）。词库编译统一由
     * 引导页/设置页的部署流程（build 缺失或用户显式部署）负责。
     */
    private fun ensureT9SchemaPatchesForDeployedSchemas(userDataDir: String) {
        val schemas = File(userDataDir).listFiles { f ->
            f.isFile && f.name.endsWith(".schema.yaml")
        }?.map { it.name.removeSuffix(".schema.yaml") } ?: return
        for (schemaId in schemas) {
            try {
                nativeEnsureT9SchemaPatches(schemaId)
            } catch (_: Throwable) {
                // 单个方案补丁失败不阻断引擎初始化
            }
        }
    }
    private external fun nativeReleaseSessionForMaintenance()
    private external fun nativeStartMaintenance(full: Boolean): Boolean
    private external fun nativeJoinMaintenance()
    private external fun nativeDeploy(): Boolean
    private external fun nativeDeploySchema(schemaId: String): Boolean
    private external fun nativeDeploySchemaListChange(added: Array<String>): Boolean
    private external fun nativeLookupText(text: String, primaryOnly: Boolean): String
    private external fun nativeOpenccConvert(configPath: String, text: String): String
    private external fun nativeGetAvailableSchemas(): Array<String>?
    private external fun nativeGetSchemaList(schemaId: String, key: String): Array<String>?
    private external fun nativeGetSchemaString(schemaId: String, key: String): String?
    private external fun nativeGetUserConfigString(key: String): String?
    private external fun nativeGetUserConfigBool(key: String): Boolean
    private external fun nativeSetUserConfigString(key: String, value: String): Boolean
    private external fun nativeSetUserConfigBool(key: String, value: Boolean): Boolean
    private external fun nativeIsModuleRegistered(moduleName: String): Boolean
    private external fun nativeUpdateLastBuildTime()
    private external fun nativeSetPageSize(schemaId: String, pageSize: Int)
    private external fun nativeDestroy()
    private external fun nativeT9SelectCandidate(pinyin: String, text: String?, textLength: Int): Boolean
    private external fun nativeT9Memorize(text: String, pinyin: String): Boolean
    private external fun nativeSetIncognito(on: Boolean)
    private external fun nativeT9Forget(text: String, pinyin: String): Boolean
    private external fun nativeUnlearn(rows: String): Int
    private external fun nativeLearn(rows: String): Int
    private external fun nativeExportUserDict(file: String): Boolean
    private external fun nativeExportUserDictForUndo(file: String): Boolean
    private external fun nativeRestoreUserDict(file: String): Int
    private external fun nativeT9SelectPinyinDirect(pinyin: String, digitLength: Int): Boolean
    private external fun nativeT9FixLetter(letter: String): Boolean
    private external fun nativeT9GetLeftPanelState(): String?
    private external fun nativeT9ClearComposition(mode: Int)
    private external fun nativeT9FlushRimeInput()
    private external fun nativeT9GetAndConsumeUndoneRightCommitCount(): Int
    private external fun nativeT9GetRemainingDigits(): String?
    private external fun nativeT9GetFirstSyllableOptions(digits: String, maxResults: Int): String?

    /**
     * 直接选择拼音：传入拼音和对应数字长度，t9_processor 替换 buffer。
     */
    fun t9SelectPinyinDirect(pinyin: String, digitLength: Int): Boolean {
        if (!isInitialized) return false
        return tryMutating(false) {
            if (!nativeHasSession() && !createSession()) return@tryMutating false
            nativeT9SelectPinyinDirect(pinyin, digitLength)
        }
    }

    /**
     * 获取 partial commit 后 t9_processor 中剩余的数字串。
     */
    fun t9GetRemainingDigits(): String {
        if (!isInitialized) return ""
        return tryLocked("") {
            nativeT9GetRemainingDigits() ?: ""
        }
    }

    /**
     * 获取左侧面板状态字符串（格式：STATE;PINYIN;DIGIT_LEN;SEL_DIGITS;PANEL_DIGITS;LEFT_LOCKED）。
     * 用于 Kotlin 侧同步 C++ 的选中拼音和面板数字。
     */
    fun t9GetLeftPanelState(): String {
        if (!isInitialized) return "IDLE;;;;;0"
        return tryLocked("IDLE;;;;;0") {
            nativeT9GetLeftPanelState() ?: "IDLE;;;;;0"
        }
    }

    /**
     * 获取并消费 P1 撤销 RightCommit 的计数。
     * 每次 P1 撤销自增 1，每次查询后自减，避免重复消费。
     */
    fun t9GetAndConsumeUndoneRightCommitCount(): Int {
        if (!isInitialized) return 0
        return tryLocked(0) {
            nativeT9GetAndConsumeUndoneRightCommitCount()
        }
    }

    /**
     * 获取首音节候选列表（P3 方案 A：替代 Kotlin T9PinyinMap.firstSyllableOptions）。
     * 返回格式 "pinyin|digitLength" 逗号分隔，如 "ji|2,li|2,j|1,k|1,l|1"。
     */
    fun t9GetFirstSyllableOptions(digits: String, maxResults: Int = 20): List<Pair<String, Int>> {
        if (!isInitialized || digits.isEmpty()) return emptyList()
        return tryLocked(emptyList()) {
            val raw = nativeT9GetFirstSyllableOptions(digits, maxResults) ?: return@tryLocked emptyList()
            if (raw.isEmpty()) return@tryLocked emptyList()
            raw.split(",").mapNotNull { entry ->
                val parts = entry.split("|")
                if (parts.size == 2) {
                    Pair(parts[0], parts[1].toIntOrNull() ?: 1)
                } else null
            }
        }
    }

    /**
     * 清空 T9Processor 全部状态（buffer + undo + state machine）+ RIME composition。
     * @param mode 0=仅清 composition（保留 local state），1=全清（clearAll 场景）
     */
    /** T9 FIFO 内提交字面数字后的全清，不允许锁竞争时丢弃清空。 */
    internal fun clearQueuedT9Composition() = mutateLocked {
        if (isInitialized && nativeHasSession()) nativeT9ClearComposition(1)
    }

    fun t9ClearComposition(mode: Int) {
        if (!isInitialized) return
        tryMutating(Unit) {
            nativeT9ClearComposition(mode)
        }
    }

    /** A queued T9 key must wait for readers and flush as one transaction, never drop a key on tryLock. */
    @androidx.annotation.WorkerThread
    internal fun processQueuedT9Key(keycode: Int): Boolean = locked {
        val processed = processKey(keycode, 0)
        if (isInitialized && nativeHasSession()) nativeT9FlushRimeInput()
        processed
    }

    /** Text committed before the current T9 composition plus its partial choices; null = unknown. */
    private var t9LeftContext: String? = null

    internal data class T9KeyResult(
        val state: RimeProcessResult,
        val composingBefore: Boolean,
        val undoneSegments: Int,
    )

    @androidx.annotation.WorkerThread
    internal fun processQueuedT9KeyAndGetResult(keycode: Int, leftContext: String? = null): T9KeyResult? = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked null
        // Only backspace needs the pre-key composition to decide whether the host may delete.
        val before = keycode == 0xff08 &&
            (!nativeGetInput().isNullOrEmpty() || !nativeT9GetRemainingDigits().isNullOrEmpty())
        if (keycode != 0xff08 && nativeGetInput().isNullOrEmpty() && nativeT9GetRemainingDigits().isNullOrEmpty()) {
            // A new composition: committed text before it is the phrase model's history.
            t9LeftContext = leftContext
            nativeSetT9LeftContext(leftContext)
        }
        val processed = processQueuedT9Key(keycode)
        val undone = if (keycode == 0xff08) nativeT9GetAndConsumeUndoneRightCommitCount() else 0
        if (undone > 0 && t9LeftContext != null) {
            // An undone partial commit is no longer history; fall back to an unknown context.
            t9LeftContext = null
            nativeSetT9LeftContext(null)
        }
        T9KeyResult(withDisplayPreedit(nativeGetProcessResult(processed)), before, undone)
    }

    /** 拂动固定字母：并入当前数字串；数字串为空时返回 null，由上层按普通字母输入处理。 */
    @androidx.annotation.WorkerThread
    internal fun fixQueuedT9Letter(letter: String): RimeProcessResult? = mutateLocked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@mutateLocked null
        if (!nativeT9FixLetter(letter)) return@mutateLocked null
        nativeT9FlushRimeInput()
        withDisplayPreedit(nativeGetProcessResult(true))
    }

    @androidx.annotation.WorkerThread
    internal fun selectQueuedT9Pinyin(pinyin: String, digitLength: Int): RimeProcessResult? = mutateLocked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@mutateLocked null
        val processed = nativeT9SelectPinyinDirect(pinyin, digitLength)
        nativeT9FlushRimeInput()
        withDisplayPreedit(nativeGetProcessResult(processed))
    }

    @androidx.annotation.WorkerThread
    internal fun selectQueuedT9Candidate(pinyin: String, text: String?, length: Int, revision: Long): Pair<Boolean, RimeProcessResult>? = locked {
        if (!isCandidateRevisionCurrent(revision) || !isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked null
        candidateRevision.incrementAndGet()
        // A partial choice becomes history for the remaining digits (ignored after a full commit).
        if (text != null) t9LeftContext?.let { t9LeftContext = it + text; nativeSetT9LeftContext(it + text) }
        val before = nativeGetInput().orEmpty()
        val caretKeys = nativePinyinEditSnapshot().getOrNull(1)?.toIntOrNull()
            ?.takeIf { it < before.length }?.let { codeKeysBefore(before, it) }
        val full = nativeT9SelectCandidate(pinyin, text?.let(::learnedText), length)
        // A caret inside the code still bounds what is left of it, as in full pinyin.
        val remaining = nativeT9GetRemainingDigits().orEmpty()
        val consumed = codeKeysBefore(before, before.length) - codeKeysBefore(remaining, remaining.length)
        t9CaretKeysAfterChoice = if (full || caretKeys == null) -1 else caretKeys - consumed
        // The keys left keep the reading the user saw, not a fresh decode of them alone.
        t9ReadingAfterChoice = t9CaretReading?.takeIf { t9CaretKeysAfterChoice > 0 && it.first == before }
            ?.let { dropReadingKeys(it.second, consumed) }.orEmpty()
        nativeT9FlushRimeInput()
        full to withDisplayPreedit(nativeGetProcessResult(true))
    }

    /** Validate identity and consume this selection's commit while holding the same lock. */
    @androidx.annotation.WorkerThread
    internal fun selectCandidateAtRevision(index: Int, revision: Long, global: Boolean = false): RimeProcessResult? = locked {
        if (!isCandidateRevisionCurrent(revision) || !isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked null
        val selected = if (global) nativeSelectCandidateByGlobalIndex(index) else nativeSelectCandidate(index)
        if (!selected) return@locked null
        candidateRevision.incrementAndGet()
        withDisplayPreedit(nativeGetProcessResult(true))
    }

    @androidx.annotation.WorkerThread
    internal fun deleteCandidateAtRevision(index: Int, revision: Long, global: Boolean = false): Boolean = locked {
        if (!isCandidateRevisionCurrent(revision) || !isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked false
        val deleted = if (global) nativeDeleteCandidateByGlobalIndex(index) else nativeDeleteCandidateOnCurrentPage(index)
        if (deleted) candidateRevision.incrementAndGet()
        deleted
    }

    /** Developer tool: the current schema's user dictionary as a Rime text snapshot (.userdb.txt). */
    @androidx.annotation.WorkerThread
    fun exportUserDict(file: String): Boolean = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked false
        nativeExportUserDict(file)
    }

    /** Developer tool: puts the user dictionary back to an [exportUserDict] snapshot; entries changed, -1 on failure. */
    @androidx.annotation.WorkerThread
    fun restoreUserDict(file: String): Int = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked -1
        nativeRestoreUserDict(file)
    }

    /**
     * Takes back learned commits (rows "text<TAB>commits") from the current schema's user dictionary: the developer
     * tool, and「删掉刚上屏的词不学习」 (one commit of the word just deleted).
     */
    @androidx.annotation.WorkerThread
    fun unlearn(rows: String): Int = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked -1
        candidateRevision.incrementAndGet()
        nativeUnlearn(rows)
    }

    /** Developer tool: teaches words the user wrote elsewhere (rows "text<TAB>pin yin<TAB>commits") to the current schema's user dictionary. */
    @androidx.annotation.WorkerThread
    fun learn(rows: String): Int = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked -1
        candidateRevision.incrementAndGet()
        nativeLearn(rows)
    }

    /** 26 键/双拼/14 键起新输入时传入光标前文，供整句词组模型重排参考。 */
    @androidx.annotation.WorkerThread
    internal fun setLeftContext(leftContext: String?) = locked(keepSpeculation = true) {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked
        if (leftContext != t9LeftContext) {
            settleSpeculation()
            t9LeftContext = leftContext
            nativeSetT9LeftContext(leftContext)
        }
    }

    /** 长按遗忘无学习记录的 2 字及以上原生中文词：压到前 4 个候选之后，再选恢复原位。 */
    @androidx.annotation.WorkerThread
    internal fun demoteZhCandidate(text: String): Boolean = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked false
        val ok = nativeDemoteZhCandidate(text)
        if (ok) candidateRevision.incrementAndGet()
        ok
    }

    /** 用户重新点选曾降权的原生中文词时自动解除降权，恢复原位。 */
    @androidx.annotation.WorkerThread
    internal fun undemoteZhCandidate(text: String): Boolean = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked false
        nativeUndemoteZhCandidate(text)
    }

    /**
     * 长按删除 = 忘掉这条候选的学习记录：词库里本来有的词回到原位，自造词消失，整句忘掉句里学过的词。
     * 原文、序号和版本在同一把锁下核对。返回 0 失败（含候选已过期）、1 已忘掉仍有候选、2 没有学习记录、3 已忘掉不再出现。
     */
    @androidx.annotation.WorkerThread
    internal fun forgetCandidateAtRevision(
        index: Int, revision: Long, expectedText: String? = null, global: Boolean = false
    ): Int = locked {
        if (index < 0 || !isCandidateRevisionCurrent(revision) || !isInitialized ||
            !nativeHasSession() || nativeIsMaintaining()) return@locked 0
        if (!expectedText.isNullOrEmpty()) {
            val actual = if (global) nativeGetCandidateBatch(index, 1).firstOrNull()?.firstOrNull()
                else nativeGetCandidates()?.getOrNull(index)
            if (actual != expectedText) return@locked 0
        }
        val result = nativeForgetCandidate(index, global)
        if (result == 1 || result == 3) candidateRevision.incrementAndGet()
        result
    }

    internal enum class ForgetUndoKind { FULL, ENGLISH_DEMOTE, ZH_DEMOTE, ENGLISH_MEMORY, ENGLISH_ASSOCIATION }

    /** 长按删除候选之前留的底，3 秒内撤销时照它放回（用户词库、英文记忆、侧表词频、固定位置或降权状态）。 */
    internal class ForgetSnapshot(
        val text: String,
        val schemaId: String,
        val input: String,
        val userDict: java.io.File,
        val englishFiles: Map<String, ByteArray?>,
        val pinnedPlace: Int?,
        val undoKind: ForgetUndoKind = ForgetUndoKind.FULL,
        val englishPrefix: String? = null,
        val onUndoRestored: (() -> Unit)? = null,
    ) {
        fun forKind(kind: ForgetUndoKind): ForgetSnapshot =
            if (undoKind == kind) this else ForgetSnapshot(text, schemaId, input, userDict, englishFiles, pinnedPlace, kind, englishPrefix, onUndoRestored)
    }

    internal class ForgetOutcome(val result: Int, val undo: ForgetSnapshot?)

    internal fun captureSideFiles(dir: java.io.File = java.io.File(userDataDir), names: List<String> = FORGET_SIDE_FILES): Map<String, ByteArray?> =
        names.associateWith { name ->
            java.io.File(dir, name).takeIf { it.isFile }?.readBytes()
        }

    internal fun restoreSideFiles(files: Map<String, ByteArray?>, dir: java.io.File = java.io.File(userDataDir)): Boolean {
        var allOk = true
        files.forEach { (name, bytes) ->
            val file = java.io.File(dir, name)
            val restored = runCatching {
                if (bytes == null) !file.exists() || file.delete()
                else {
                    file.parentFile?.mkdirs()
                    file.writeBytes(bytes)
                    true
                }
            }.getOrDefault(false)
            if (!restored) allOk = false
        }
        return allOk
    }

    @androidx.annotation.WorkerThread
    internal fun forgetCandidateUndoable(
        index: Int,
        revision: Long,
        expectedText: String,
        global: Boolean,
        snapshotFile: java.io.File,
    ): ForgetOutcome = locked {
        if (index < 0 || expectedText.isEmpty() || !isCandidateRevisionCurrent(revision) ||
            !isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked ForgetOutcome(0, null)
        val actual = if (global) nativeGetCandidateBatch(index, 1).firstOrNull()?.firstOrNull()
            else nativeGetCandidates()?.getOrNull(index)
        if (actual != expectedText) return@locked ForgetOutcome(0, null)
        val sentenceCode = composedSentenceCode(expectedText)
        val snapshot = runCatching {
            snapshotFile.parentFile?.mkdirs()
            snapshotFile.delete()
            if (!nativeExportUserDictForUndo(snapshotFile.path)) return@runCatching null
            val dir = java.io.File(userDataDir)
            val sideFiles = captureSideFiles(dir, FORGET_SIDE_FILES)
            val pin = nativeCandidatePinInfo(expectedText)?.takeIf { it.getOrNull(0) == 1 }?.getOrElse(1) { 0 }
            ForgetSnapshot(
                expectedText,
                nativeGetCurrentSchema().orEmpty(),
                nativeGetInput().orEmpty(),
                snapshotFile,
                sideFiles,
                pin,
            )
        }.getOrNull()
        val rawResult = nativeForgetCandidate(index, global)
        val result = if ((rawResult == 1 || rawResult == 2) && sentenceCode != null &&
            com.kingzcheung.xime.settings.SentenceBlockList.block(java.io.File(userDataDir), sentenceCode, expectedText)
        ) {
            nativeRefreshComposition()
            FORGET_SENTENCE_BLOCKED
        } else {
            rawResult
        }
        if (result == 1 || result == 3 || result == FORGET_SENTENCE_BLOCKED) candidateRevision.incrementAndGet()
        ForgetOutcome(result, snapshot.takeIf { result in UNDOABLE_FORGET_RESULTS || result == 2 })
    }

    /** [text] 是引擎前几个候选里现拼的整句时，它盖住的那段编码（去掉分隔符）；不是整句或对不上时 null。须在锁内调用。 */
    private fun composedSentenceCode(text: String): String? {
        if (userDataDir.isEmpty() || nativeIsAsciiMode()) return null
        val input = nativeGetInput().orEmpty()
        val row = nativeInspectCandidates(10).firstOrNull { candidateRow ->
            if (candidateRow.getOrNull(0) != text) return@firstOrNull false
            val componentCount = candidateRow.getOrNull(9).orEmpty().split(';').count { it.isNotEmpty() }
            componentCount >= 2
        } ?: return null
        val start = row.getOrNull(5)?.toIntOrNull() ?: return null
        val end = row.getOrNull(6)?.toIntOrNull() ?: return null
        if (start !in 0..end || end > input.length) return null
        return com.kingzcheung.xime.settings.SentenceBlockList.normalizeCode(input.substring(start, end))
            .takeIf { it.isNotEmpty() }
    }

    private fun restoreEnglishFiles(files: Map<String, ByteArray?>): Boolean = restoreSideFiles(files)

    private fun restorePinAfterRefresh(text: String, pinnedPlace: Int?) {
        val place = pinnedPlace ?: return
        restorePinPlace(
            place = place,
            pinTop = { nativeSetCandidatePinned(text, true) },
            pinAt = { target -> nativeSetCandidatePinnedAt(text, target) },
        )
    }

    /** 撤销刚才的长按删除：先还原词库与侧表并重建菜单，再按 place=0 / >=1 恢复固定位置（E-24）。 */
    @androidx.annotation.WorkerThread
    internal fun undoForget(snapshot: ForgetSnapshot): Boolean = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked false
        if (snapshot.undoKind == ForgetUndoKind.ENGLISH_ASSOCIATION) {
            val restored = restoreEnglishFiles(snapshot.englishFiles)
            snapshot.onUndoRestored?.invoke()
            return@locked restored
        }
        if (nativeGetCurrentSchema().orEmpty() != snapshot.schemaId || nativeGetInput().orEmpty() != snapshot.input) return@locked false
        candidateRevision.incrementAndGet()
        val ok = when (snapshot.undoKind) {
            ForgetUndoKind.FULL -> {
                if (nativeRestoreUserDict(snapshot.userDict.path) < 0) return@locked false
                restoreEnglishFiles(snapshot.englishFiles)
            }
            ForgetUndoKind.ENGLISH_DEMOTE, ForgetUndoKind.ENGLISH_MEMORY -> restoreEnglishFiles(snapshot.englishFiles)
            ForgetUndoKind.ZH_DEMOTE -> nativeUndemoteZhCandidate(snapshot.text)
            ForgetUndoKind.ENGLISH_ASSOCIATION -> true
        }
        // 必须先刷新候选菜单，candidate_pins.cc 才能查到 MenuPlace != 0 并恢复固定位（E-24）。
        nativeRefreshComposition()
        restorePinAfterRefresh(snapshot.text, snapshot.pinnedPlace)
        ok
    }

    /**
     * 长按卡片用：[text] 在当前编码下是否已固定；null＝不能固定（没在组词，或引擎正忙）。
     * 主线程调用，拿不到锁不等待。
     */
    internal fun candidatePinState(text: String): Boolean? = tryLocked(null) {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@tryLocked null
        when (nativeCandidatePinState(text)) { 1 -> true; 0 -> false; else -> null }
    }

    /** 长按卡片的固定信息：已固定时 [pinnedPlace] 是固定的位置（0 排第一）；[menuPlace] 是现在排第几（0 没找到）。 */
    internal class PinInfo(val pinned: Boolean, val pinnedPlace: Int, val menuPlace: Int)

    /** 同 [candidatePinState]，再带上位置；null＝不能固定。主线程调用，拿不到锁不等待。 */
    internal fun candidatePinInfo(text: String): PinInfo? = tryLocked(null) {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@tryLocked null
        val info = nativeCandidatePinInfo(text) ?: return@tryLocked null
        when (info.getOrNull(0)) {
            1 -> PinInfo(true, info.getOrElse(1) { 0 }, info.getOrElse(2) { 0 })
            0 -> PinInfo(false, 0, info.getOrElse(2) { 0 })
            else -> null
        }
    }

    /** 删除当前页或全局索引处的候选，用于长按删词。 */
    @androidx.annotation.WorkerThread
    internal fun setCandidatePinnedAtRevision(text: String, pinned: Boolean, revision: Long): Boolean = locked {
        if (!isCandidateRevisionCurrent(revision) || !isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked false
        val ok = nativeSetCandidatePinned(text, pinned)
        if (ok) candidateRevision.incrementAndGet()
        ok
    }

    /** 若当前编码下固定了 [text]，一并取消固定（英文记忆遗忘时防残留）。 */
    @androidx.annotation.WorkerThread
    internal fun unpinCandidateIfPinned(text: String): Boolean = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked false
        val ok = nativeSetCandidatePinned(text, false)
        if (ok) candidateRevision.incrementAndGet()
        ok
    }

    /** 固定在第 [place] 位：当前编码下锁在这个位置，没固定的词照常学习。候选过期时不做。 */
    @androidx.annotation.WorkerThread
    internal fun setCandidatePinnedAtPlace(text: String, place: Int, revision: Long): Boolean = locked {
        if (!isCandidateRevisionCurrent(revision) || !isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked false
        val ok = nativeSetCandidatePinnedAt(text, place)
        if (ok) candidateRevision.incrementAndGet()
        ok
    }

    /** 一条固定：编码（九键是数字）、词、第几位（0 排第一）。 */
    internal data class Pin(val code: String, val text: String, val place: Int)

    /** 设置页（我的短语）列出的固定。 */
    @androidx.annotation.WorkerThread
    internal fun listPins(): List<Pin> = locked {
        if (!isInitialized || nativeIsMaintaining()) emptyList()
        else nativeListPins().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 3) null else Pin(parts[0], parts[1], parts[2].toIntOrNull() ?: 0)
        }
    }

    /** 设置页按编码固定（[place] 0 排第一）。下次打这个编码时生效。 */
    @androidx.annotation.WorkerThread
    internal fun pinCode(code: String, text: String, place: Int): Boolean = locked {
        if (!isInitialized || nativeIsMaintaining()) return@locked false
        candidateRevision.incrementAndGet()
        nativePinCode(code, text, place)
    }

    @androidx.annotation.WorkerThread
    internal fun unpinCode(code: String, text: String): Boolean = locked {
        if (!isInitialized || nativeIsMaintaining()) return@locked false
        candidateRevision.incrementAndGet()
        nativeUnpinCode(code, text)
    }

    @androidx.annotation.WorkerThread
    internal fun restoreSuppressedCandidate(text: String): Boolean = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked false
        candidateRevision.incrementAndGet()
        nativeRestoreSuppressedCandidate(text)
    }

    @androidx.annotation.WorkerThread
    internal fun getSuppressedCandidates(): List<String> = locked {
        if (!isInitialized || nativeIsMaintaining()) emptyList()
        else nativeGetSuppressedCandidates().toList()
    }

    /** 旧版本 26 键长按屏蔽的候选，只供设置页恢复。 */
    @androidx.annotation.WorkerThread
    internal fun getHiddenCandidates(): List<String> = locked {
        if (!isInitialized || nativeIsMaintaining()) emptyList()
        else nativeGetHiddenCandidates().toList()
    }

    @androidx.annotation.WorkerThread
    internal fun restoreHiddenCandidate(text: String): Boolean = locked {
        if (!isInitialized || nativeIsMaintaining()) return@locked false
        candidateRevision.incrementAndGet()
        nativeRestoreHiddenCandidate(text)
    }

    internal fun t9ScoringStatus(): String = locked {
        if (isInitialized) nativeT9ScoringStatus() else "uninitialized"
    }

    /** 0: no model work, 1: pending, 2: ready. Inference never holds rimeLock. */
    internal fun t9RefinementState(): Int = locked {
        if (!isInitialized || !nativeHasSession()) 0 else nativeT9RefinementState()
    }

    internal fun refineQueuedT9Result(revision: Long): RimeProcessResult? = locked {
        if (!isCandidateRevisionCurrent(revision) || !isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked null
        val before = nativeGetProcessResult(true)
        if (!nativeRefineT9Sentences()) return@locked null
        val after = nativeGetProcessResult(true)
        // 重排没有改变候选与编码时不升版本、不重新发布：此前看到的候选仍然有效，点击不会被当作过期丢弃。
        if (before.preeditText == after.preeditText && before.candidates.contentEquals(after.candidates)) return@locked null
        candidateRefinements.record(revision, candidateRevision.incrementAndGet())
        withDisplayPreedit(after)
    }
    private external fun nativeReloadSessionAfterMaintenance(): Boolean
    private external fun nativeT9RefinementState(): Int
    private external fun nativeRefineT9Sentences(): Boolean
    private external fun nativeRefineOmission(): Boolean

    internal fun refineOmission(revision: Long): Boolean = locked {
        if (!isCandidateRevisionCurrent(revision) || !isInitialized || !nativeHasSession() || nativeIsMaintaining())
            return@locked false
        if (!nativeRefineOmission()) return@locked false
        candidateRefinements.record(revision, candidateRevision.incrementAndGet())
        true
    }

    @androidx.annotation.WorkerThread
    internal fun readQueuedResult(): RimeProcessResult? = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) null
        else withDisplayPreedit(nativeGetProcessResult(true))
    }

    @androidx.annotation.WorkerThread
    internal fun readQueuedInput(): String? = locked(keepSpeculation = true) {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) null
        else keySpeculation.pendingBefore ?: nativeGetInput().orEmpty()
    }

    @androidx.annotation.WorkerThread
    internal fun readQueuedComposition(): RimeComposition? = locked {
        if (!isInitialized || !nativeHasSession() || nativeIsMaintaining()) return@locked null
        val result = nativeGetComposition()
        noteCommit(result.committedText)
        result.copy(preedit = displayPreedit(result.input, result.preedit, result.candidates),
            engineRevision = candidateRevision.get())
    }

    internal fun isCandidateRevisionCurrent(revision: Long): Boolean =
        revision != 0L && revision == candidateRevision.get()

    /** Null means stale/unavailable; an empty list means this valid snapshot has no more candidates. */
    @androidx.annotation.WorkerThread
    internal fun readCandidateBatch(revision: Long, offset: Int, count: Int): List<RimeCandidate>? = locked {
        require(offset >= 0 && count in 1..64)
        if (revision == 0L || revision != candidateRevision.get() || !isInitialized ||
            !nativeHasSession() || nativeIsMaintaining()) return@locked null
        nativeGetCandidateBatch(offset, count).map { pair -> RimeCandidate(pair[0], pair[1]) }
    }

    private external fun nativeGetCandidateBatch(offset: Int, count: Int): Array<Array<String>>

    /**
     * 执行 T9Processor 累积的待发送引擎动作（set_input → compose / clear 等）。
     *
     * 异步 flush 模型：T9 处理器在 processKey 内只标记待发送内容（SendToRime），
     * 真正触发引擎 compose 的调用延迟到此处执行。必须由调用方保证在
     * processKey 之后的**后台线程**调用，避免引擎 compose（2-23ms）阻塞 UI 线程。
     */
    fun t9FlushRimeInput() {
        if (!isInitialized) return
        tryMutating(Unit) {
            nativeT9FlushRimeInput()
        }
    }

    fun deploySchema(schemaId: String): Boolean {
        if (!isInitialized) return false
        try { return nativeDeploySchema(schemaId) } finally { sessionReplaced() }
    }

    fun updateLastBuildTime() {
        if (!isInitialized) return
        nativeUpdateLastBuildTime()
    }
}

/**
 * 编码内光标走一步后的位置：[confirmed] 之前已选定不可进入，到两端返回 null（不绕回）。
 * 手打的音节分隔符 ' 不是字母，跨过它时连带多走一格。
 */
internal fun compositionCaretStep(input: String, caret: Int, confirmed: Int, delta: Int): Int? {
    val low = confirmed.coerceIn(0, input.length)
    if (delta == 0 || caret !in low..input.length) return null
    var target = caret
    if (delta > 0) {
        if (target >= input.length) return null
        target++
        while (target < input.length && input[target - 1] == '\'') target++
    } else {
        if (target <= low) return null
        target--
        while (target > low && input[target] == '\'') target--
    }
    return target
}

/**
 * One Backspace in a composition. When it empties the input the composition is cleared, and the clear starts a
 * new candidate revision, so the result to publish is read after it. The one read before the clear is stale:
 * publishing drops it and the last letter stays on screen (clipboard search, 11-03).
 */
internal inline fun backspaceComposition(
    backspace: () -> RimeProcessResult,
    clear: () -> Unit,
    reread: (RimeProcessResult) -> RimeProcessResult,
): RimeProcessResult {
    val result = backspace()
    if (result.inputText.isNotEmpty()) return result
    clear()
    return reread(result)
}

/** 删的是现算整句：同一串编码不再把它排第一，手选一次或撤销就回到原位。 */
internal const val FORGET_SENTENCE_BLOCKED = 5

/** 删的是中英混输候选（例如 洗haunt）：英文词写入降权表，小写不再自动拼出，大写或纯英文手打可恢复。 */
internal const val FORGET_MIXED_DEMOTED = 6

/** 忘掉后能撤销的结果：1 已忘掉仍有候选、3 已忘掉未再看到、4 英文词后移、5 整句不再首选、6 混输隐藏。 */
internal val UNDOABLE_FORGET_RESULTS = setOf(1, 3, 4, FORGET_SENTENCE_BLOCKED, FORGET_MIXED_DEMOTED)

/** 撤销忘记后恢复固定位置：`place == 0` 走置顶接口，避免传 0 给要求 `place >= 1` 的 `SetPinnedAt`（E-24）。 */
internal inline fun restorePinPlace(
    place: Int,
    pinTop: () -> Boolean,
    pinAt: (Int) -> Boolean,
): Boolean = if (place == 0) pinTop() else pinAt(place)

/** 英文侧表（与 `RimeEngine` 伴生对象解耦，避免单测触发 `System.loadLibrary("rime_jni")`）。 */
internal val ENGLISH_FORGET_SIDE_FILES: List<String> = listOf(
    com.kingzcheung.xime.settings.EnglishWordMemory.FILE_NAME,
    com.kingzcheung.xime.settings.EnglishWordMemory.FREQ_FILE_NAME,
    com.kingzcheung.xime.settings.EnglishWordMemory.DEMOTED_FILE_NAME,
    com.kingzcheung.xime.settings.EnglishCandidatePins.FILE_NAME,
)

/** 长按删除候选前需要一并快照的侧表（含英文侧表、整句屏蔽与中文词频/CyLM 学习层）。 */
internal val FORGET_SIDE_FILES: List<String> = ENGLISH_FORGET_SIDE_FILES + listOf(
    com.kingzcheung.xime.settings.SentenceBlockList.FILE_NAME,
    "cyime_zh_word_freq.txt",
    "cylm_learned.tsv",
)

/** 繁体输出时将九键学习/退格减学习的词条转回简体对齐底表词库（#698）。 */
internal inline fun resolveLearnedText(text: String, learnAsSimplified: Boolean, simplify: (String) -> String): String =
    if (learnAsSimplified) simplify(text) else text
