package com.kingzcheung.xime.service

import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.association.SpellCorrectionCandidate
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 英文拼写纠错与可选自动纠正策略（Gboard 精简风格）：
 * 1. [SPELL_CORRECTION_PREF_KEY]（默认开）：在英文直输候选栏提供邻键误触、换位、漏多字与漏空格拆词建议，
 *    首位仍保留原拼写，不强行改写。
 * 2. [AUTO_CORRECT_PREF_KEY]（默认关）：按空格或英文句末标点时，对不在词典且高把握的拼写错误自动替换，
 *    紧接着按退格键可一键撤销回原拼写，并记住本次拒绝防止反复改写。
 */
internal object EnglishAutoCorrect {
    const val SPELL_CORRECTION_PREF_KEY = "english_spell_correction"
    const val AUTO_CORRECT_PREF_KEY = "english_auto_correct"
    const val REJECTED_PAIRS_PREF_KEY = "english_auto_correct_rejected_pairs"
    private val rejectedReloadRevision = java.util.concurrent.atomic.AtomicLong(0L)

    /** 通知所有英文自动纠错追踪器从 SharedPreferences 重新读取拒绝词对（如备份恢复后防止旧内存覆写）。 */
    fun notifyRejectedPrefsReloaded() {
        rejectedReloadRevision.incrementAndGet()
    }

    internal fun currentRejectedReloadRevision(): Long = rejectedReloadRevision.get()

    private const val DELIMITER_PUNCTUATION = ",.?!:;"
    private const val STANDALONE_I_BEFORE_OPENERS = "\"“([{"
    private const val TECHNICAL_BOUNDARY_CHARS = ".@/_-:\\"
    private val URL_LEAD_TOKENS = setOf("www", "http", "https", "ftp", "mailto")

    fun isSpellCorrectionEnabled(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).getBoolean(SPELL_CORRECTION_PREF_KEY, true)

    fun setSpellCorrectionEnabled(context: Context, enabled: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(SPELL_CORRECTION_PREF_KEY, enabled)
            .apply()
    }

    fun isAutoCorrectEnabled(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).getBoolean(AUTO_CORRECT_PREF_KEY, false)

    fun setAutoCorrectEnabled(context: Context, enabled: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(AUTO_CORRECT_PREF_KEY, enabled)
            .apply()
    }

    /** 仅纯 ASCII 字母词（含独立小写 i -> I），排除全大写缩写（NASA/API）与驼峰写法（iPhone/myVar）。 */
    fun isEligibleWord(typed: String): Boolean {
        if (typed == "i") return true
        if (typed.length !in 2..24) return false
        if (!typed.all { it in 'a'..'z' || it in 'A'..'Z' }) return false
        // 全大写缩写不自动纠正
        if (typed.all { it.isUpperCase() }) return false
        // 首字母之后出现大写（驼峰/专有名词）不自动纠正
        if (typed.drop(1).any { it.isUpperCase() }) return false
        return true
    }

    fun isAutoCorrectPunctuation(key: String): Boolean =
        key.length == 1 && key[0] in DELIMITER_PUNCTUATION

    /**
     * 宿主输入框是否允许自然语言自动改写：
     * - 普通搜索框（IME_ACTION_SEARCH）默认保留原始查询串，只给手点建议，不自动改写；
     * - 显式声明 TYPE_TEXT_FLAG_NO_SUGGESTIONS 的输入框（代码/账号/激活码等）关闭自动改写。
     */
    fun isEditorAutoCorrectEligible(info: EditorInfo?): Boolean {
        if (info == null) return true
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        if (action == EditorInfo.IME_ACTION_SEARCH) return false
        if ((info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) return false
        return true
    }

    /**
     * 确定性必大写（`i -> I`、星期、无歧义月份/语言、常见专名）：
     * 仅排除搜索框；TIM/QQ 等聊天框常带 NO_SUGGESTIONS，不因此拦掉确定性大写（与 EditorInfoClassifier.isSecretEditor 同口径），
     * 密码/终端/URL/邮箱/数字框仍由调用方的 isSecretEditor / field.scoped 拦截。
     */
    fun isEditorDeterministicCapEligible(info: EditorInfo?): Boolean {
        if (info == null) return true
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        return action != EditorInfo.IME_ACTION_SEARCH
    }

    /**
     * 检查光标前后的字符边界是否允许对 [typed] 执行自动纠正（或高亮预告）：
     * - 光标右侧紧贴字母或数字（如在已有词中间插字、在 `OS` 前敲 `i`）不自动改；
     * - 独立 `i -> I` 仅允许段首、空白后或双引号/括号后（`"i agree"`），排除 `'i'`、`foo.i`、`a@i.com`、`i2` 及明确小写；
     * - 一般词若前接 `.@/_-:\` 或字母/数字（域名、邮箱、文件名、代码标识符），不自动改；
     * - 句点 `.` 触发时额外排除 `www.` / `http.` / 数字后版本片段。
     */
    fun isBoundaryEligibleForWord(
        typed: String,
        beforeChar: Char?,
        afterChar: Char?,
        triggerPunctuation: String? = null,
        explicitLower: Boolean = false,
    ): Boolean {
        if (typed.isEmpty()) return false
        if (afterChar != null && afterChar.isLetterOrDigit()) return false
        if (typed == "i") {
            if (explicitLower) return false
            if (beforeChar != null && !beforeChar.isWhitespace() && beforeChar !in STANDALONE_I_BEFORE_OPENERS) {
                return false
            }
            return true
        }
        if (beforeChar != null && (beforeChar.isLetterOrDigit() || beforeChar in TECHNICAL_BOUNDARY_CHARS)) {
            return false
        }
        if (triggerPunctuation == "." && typed.lowercase() in URL_LEAD_TOKENS) {
            return false
        }
        return true
    }

    /** 基于 SharedPreferences 的跨会话拒绝纠错对持久化存储（最多保留 128 对，无痕/密码框不写入）。 */
    fun createRejectStore(context: Context): RejectPairStore {
        return object : RejectPairStore {
            private fun prefs() = SettingsPreferences.getPrefsPublic(context.applicationContext ?: context)

            override fun load(): LinkedHashMap<AutoCorrectRejectPair, RejectPairRecord> {
                val raw = prefs()
                    .getString(REJECTED_PAIRS_PREF_KEY, null)
                    .orEmpty()
                return parseRejectRecords(raw)
            }

            override fun save(records: Map<AutoCorrectRejectPair, RejectPairRecord>) {
                prefs().edit()
                    .putString(REJECTED_PAIRS_PREF_KEY, formatRejectRecords(records))
                    .apply()
            }
        }
    }

    internal fun parseRejectRecords(raw: String): LinkedHashMap<AutoCorrectRejectPair, RejectPairRecord> {
        val result = LinkedHashMap<AutoCorrectRejectPair, RejectPairRecord>()
        if (raw.isBlank()) return result
        for (line in raw.lineSequence()) {
            val parts = line.split('\t')
            if (parts.size < 4) continue
            val typed = parts[0].trim().lowercase()
            val corrected = parts[1].trim().lowercase()
            val sessions = parts[2].toIntOrNull() ?: continue
            val lastToken = parts[3]
            if (typed.isEmpty() || corrected.isEmpty()) continue
            result[AutoCorrectRejectPair(typed, corrected)] = RejectPairRecord(
                sessionCount = sessions.coerceAtLeast(1),
                lastSessionToken = lastToken,
                permanent = sessions >= 2,
            )
        }
        return result
    }

    internal fun formatRejectRecords(records: Map<AutoCorrectRejectPair, RejectPairRecord>): String =
        records.entries.joinToString("\n") { (pair, rec) ->
            "${pair.typed}\t${pair.corrected}\t${rec.sessionCount}\t${rec.lastSessionToken}"
        }

    /**
     * 从光标前一段文本中提取紧挨在当前词前面的上一个英文词（供 Bigram 上下文打分）。
     * [beforeCursor] 结尾包含 [currentPending]（可为空串，表示刚准备打新词时）。
     */
    fun extractPreviousWord(beforeCursor: CharSequence?, currentPending: String = ""): String? {
        if (beforeCursor.isNullOrEmpty()) return null
        val text = beforeCursor.toString()
        var end = if (currentPending.isNotEmpty() && text.endsWith(currentPending)) {
            text.length - currentPending.length
        } else {
            text.length
        }
        // 必须与前词之间有空白分隔（不能是紧贴在同一个词后面）
        val beforeSpace = end
        while (end > 0 && text[end - 1].isWhitespace()) end--
        if (end == beforeSpace) return null
        // 跳过少量闭合引号/括号
        while (end > 0 && text[end - 1] in "\"')]}“”’") end--
        if (end <= 0) return null
        val wordEnd = end
        while (end > 0 && (text[end - 1] in 'a'..'z' || text[end - 1] in 'A'..'Z' || text[end - 1] == '\'' || text[end - 1] == '\u2019')) {
            end--
        }
        val raw = text.substring(end, wordEnd).trim('\'', '\u2019')
        if (raw.isEmpty() || raw.length > 24) return null
        return raw.lowercase()
    }
}

internal data class AutoCorrectRejectPair(
    val typed: String,
    val corrected: String,
)

internal data class RejectPairRecord(
    val sessionCount: Int,
    val lastSessionToken: String,
    val permanent: Boolean,
)

internal interface RejectPairStore {
    fun load(): LinkedHashMap<AutoCorrectRejectPair, RejectPairRecord>
    fun save(records: Map<AutoCorrectRejectPair, RejectPairRecord>)
}

/** 刚刚触发的自动纠正快照：紧接着按一次退格时可一键撤销回 [originalTyped]。 */
internal data class AutoCorrectUndoState(
    val originalTyped: String,
    val correctedWord: String,
    val committedText: String,
    val sessionId: Long,
    val wasAutoCapped: Boolean,
)

/**
 * 追踪当前输入会话的自动纠正撤销快照与用户拒绝过的「原词 -> 纠错词」对：
 * - 第 1 次明确拒绝（退格撤销或点选原文）后，本会话该纠错对只提示、不再自动替换；
 * - 跨 2 个不同输入会话均明确拒绝同一纠错对后，持久化为“此对只提示”（不影响正常输入目标词或其他候选）；
 * - 若退格撤销后用户继续把整词删空，视为清空误触，自动回滚本次拒绝与持久化计数。
 */
internal class EnglishAutoCorrectTracker(
    private val store: RejectPairStore? = null,
) {
    companion object {
        private const val MAX_SESSION_REJECTED = 64
        private const val MAX_PERSISTED_REJECTED = 128
    }

    @Volatile var pendingUndo: AutoCorrectUndoState? = null
        private set

    private val sessionRejected = LinkedHashSet<AutoCorrectRejectPair>()
    private var persistedLoaded = false
    private var observedReloadRevision = -1L
    private val persisted = LinkedHashMap<AutoCorrectRejectPair, RejectPairRecord>()

    private var activeUndoneOriginal: String? = null
    private var activeUndoneCurrent: String? = null
    private var activeUndonePair: AutoCorrectRejectPair? = null
    private var activeUndonePrevPersisted: RejectPairRecord? = null
    private var activeUndoneWasInSession: Boolean = false
    private var activeUndonePersistedChanged: Boolean = false

    private fun ensurePersistedLoaded() {
        val rev = EnglishAutoCorrect.currentRejectedReloadRevision()
        if (persistedLoaded && observedReloadRevision == rev) return
        reloadPersistedInternal(rev)
    }

    /** 立即从存储重载持久化拒绝词对，丢弃基于旧内存快照的撤销回滚记录。 */
    @Synchronized
    fun reloadPersisted() {
        reloadPersistedInternal(EnglishAutoCorrect.currentRejectedReloadRevision())
    }

    private fun reloadPersistedInternal(rev: Long) {
        persistedLoaded = true
        observedReloadRevision = rev
        persisted.clear()
        activeUndonePrevPersisted = null
        activeUndonePersistedChanged = false
        val activeStore = store ?: return
        runCatching { persisted.putAll(activeStore.load()) }
    }

    private fun savePersisted() {
        val activeStore = store ?: return
        while (persisted.size > MAX_PERSISTED_REJECTED) {
            val it = persisted.entries.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            } else break
        }
        runCatching { activeStore.save(LinkedHashMap(persisted)) }
    }

    @Synchronized
    fun armUndo(state: AutoCorrectUndoState) {
        pendingUndo = state
    }

    @Synchronized
    fun clearUndo() {
        pendingUndo = null
    }

    @Synchronized
    fun takeUndo(sessionId: Long): AutoCorrectUndoState? {
        val current = pendingUndo ?: return null
        pendingUndo = null
        return current.takeIf { it.sessionId == sessionId }
    }

    /** 退格撤销刚触发的自动纠错后，追踪用户是保留该词还是继续把整词删空。 */
    @Synchronized
    fun noteUndoneWord(
        word: String,
        corrected: String = "",
        sessionToken: String = "",
        allowPersist: Boolean = false,
    ) {
        val typedKey = word.lowercase().trim()
        val corrKey = corrected.lowercase().trim()
        if (typedKey.isEmpty()) return
        ensurePersistedLoaded()
        val pair = AutoCorrectRejectPair(typedKey, corrKey)
        activeUndoneOriginal = typedKey
        activeUndoneCurrent = typedKey
        activeUndonePair = pair
        activeUndoneWasInSession = pair in sessionRejected
        activeUndonePrevPersisted = if (corrKey.isNotEmpty()) persisted[pair] else null
        activeUndonePersistedChanged = false
        noteRejectedInternal(pair, sessionToken, allowPersist, trackUndoChange = true)
    }

    /** 用户继续退格删字：若把刚撤销出来的原词彻底删空，说明只是清空文字，回滚本次拒绝与持久化记录。 */
    @Synchronized
    fun onPendingEnglishTrimmed(remaining: String) {
        val orig = activeUndoneOriginal ?: return
        val cur = activeUndoneCurrent ?: return
        val next = remaining.lowercase().trim()
        if (next.isEmpty()) {
            val pair = activeUndonePair
            if (pair != null) {
                if (!activeUndoneWasInSession) {
                    sessionRejected.remove(pair)
                }
                if (activeUndonePersistedChanged) {
                    val prev = activeUndonePrevPersisted
                    if (prev == null) persisted.remove(pair) else persisted[pair] = prev
                    savePersisted()
                }
            }
            clearActiveUndoTracking()
        } else if (cur.startsWith(next)) {
            activeUndoneCurrent = next
        } else {
            clearActiveUndoTracking()
        }
    }

    /** 用户提交了撤销后的词或开始输入其他内容：结束撤销删除追踪（保留之前的拒绝记录）。 */
    @Synchronized
    fun finishUndoneTracking() {
        clearActiveUndoTracking()
    }

    private fun clearActiveUndoTracking() {
        activeUndoneOriginal = null
        activeUndoneCurrent = null
        activeUndonePair = null
        activeUndonePrevPersisted = null
        activeUndoneWasInSession = false
        activeUndonePersistedChanged = false
    }

    @Synchronized
    fun noteRejected(
        word: String,
        corrected: String = "",
        sessionToken: String = "",
        allowPersist: Boolean = false,
    ) {
        val typedKey = word.lowercase().trim()
        val corrKey = corrected.lowercase().trim()
        if (typedKey.isEmpty()) return
        ensurePersistedLoaded()
        noteRejectedInternal(AutoCorrectRejectPair(typedKey, corrKey), sessionToken, allowPersist, trackUndoChange = false)
    }

    private fun noteRejectedInternal(
        pair: AutoCorrectRejectPair,
        sessionToken: String,
        allowPersist: Boolean,
        trackUndoChange: Boolean,
    ) {
        sessionRejected.remove(pair)
        sessionRejected.add(pair)
        while (sessionRejected.size > MAX_SESSION_REJECTED) {
            val it = sessionRejected.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            } else break
        }
        if (allowPersist && pair.corrected.isNotEmpty() && sessionToken.isNotEmpty()) {
            val existing = persisted[pair]
            val updated = when {
                existing == null -> RejectPairRecord(
                    sessionCount = 1,
                    lastSessionToken = sessionToken,
                    permanent = false,
                )
                existing.permanent -> existing
                existing.lastSessionToken != sessionToken -> RejectPairRecord(
                    sessionCount = existing.sessionCount + 1,
                    lastSessionToken = sessionToken,
                    permanent = true,
                )
                else -> existing
            }
            if (updated != existing) {
                persisted.remove(pair)
                persisted[pair] = updated
                savePersisted()
                if (trackUndoChange) activeUndonePersistedChanged = true
            }
        }
    }

    @Synchronized
    fun clearRejected(word: String): Boolean = clearRejectedUndoable(word) != null

    /** 移除与 [word] 相关的纠错屏蔽记录；有变动时返回可无损恢复的撤销闭包（E-23）。 */
    @Synchronized
    fun clearRejectedUndoable(word: String): (() -> Unit)? {
        val key = word.lowercase().trim()
        if (key.isEmpty()) return null
        ensurePersistedLoaded()
        val prevActiveUndo = activeUndoneOriginal
        if (activeUndoneOriginal == key) {
            clearActiveUndoTracking()
        }
        val removedSession = sessionRejected.filter { it.typed == key || it.corrected == key }
        if (removedSession.isNotEmpty()) {
            sessionRejected.removeAll(removedSession.toSet())
        }
        val removedPersisted = persisted.filterKeys { it.typed == key || it.corrected == key }.toMap()
        if (removedPersisted.isNotEmpty()) {
            removedPersisted.keys.forEach { persisted.remove(it) }
            savePersisted()
        }
        if (removedSession.isEmpty() && removedPersisted.isEmpty()) return null
        return {
            synchronized(this) {
                sessionRejected.addAll(removedSession)
                if (removedPersisted.isNotEmpty()) {
                    persisted.putAll(removedPersisted)
                    savePersisted()
                }
                if (prevActiveUndo == key && activeUndoneOriginal == null) {
                    activeUndoneOriginal = key
                }
            }
        }
    }

    @Synchronized
    fun resetForSession() {
        pendingUndo = null
        sessionRejected.clear()
        clearActiveUndoTracking()
    }

    @Synchronized
    fun isRejected(word: String, corrected: String? = null): Boolean {
        val typedKey = word.lowercase().trim()
        if (typedKey.isEmpty()) return false
        if (AutoCorrectRejectPair(typedKey, "") in sessionRejected) return true
        val corrKey = corrected?.lowercase()?.trim().orEmpty()
        if (corrKey.isEmpty()) return false
        val pair = AutoCorrectRejectPair(typedKey, corrKey)
        if (pair in sessionRejected) return true
        ensurePersistedLoaded()
        return persisted[pair]?.permanent == true
    }

    fun canAutoCorrect(
        typed: String,
        candidate: SpellCorrectionCandidate?,
        isEligibleContext: Boolean,
    ): SpellCorrectionCandidate? {
        if (!isEligibleContext || candidate == null) return null
        if (!EnglishAutoCorrect.isEligibleWord(typed)) return null
        if (isRejected(typed, candidate.word)) return null
        if (candidate.word == typed) return null
        return candidate
    }
}
