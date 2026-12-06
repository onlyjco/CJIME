package com.kingzcheung.xime.service

import android.content.Context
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

    private const val DELIMITER_PUNCTUATION = ",.?!:;"
    private const val MAX_REJECTED_WORDS = 64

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

    /** 仅纯 ASCII 字母词，排除全大写缩写（NASA/API）与驼峰写法（iPhone/myVar）。 */
    fun isEligibleWord(typed: String): Boolean {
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

/** 刚刚触发的自动纠正快照：紧接着按一次退格时可一键撤销回 [originalTyped]。 */
internal data class AutoCorrectUndoState(
    val originalTyped: String,
    val correctedWord: String,
    val committedText: String,
    val sessionId: Long,
    val wasAutoCapped: Boolean,
)

/**
 * 追踪当前输入会话的自动纠正撤销快照与用户退格拒绝过的原拼写集合。
 * 拒绝过的拼写在同一输入法进程内不再自动纠正，避免用户想打专有名词/梗词时反复被改。
 */
internal class EnglishAutoCorrectTracker {
    @Volatile var pendingUndo: AutoCorrectUndoState? = null
        private set

    private val rejected = LinkedHashSet<String>()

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

    @Synchronized
    fun noteRejected(word: String) {
        val key = word.lowercase().trim()
        if (key.isEmpty()) return
        rejected.remove(key)
        rejected.add(key)
        while (rejected.size > 64) {
            val it = rejected.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            } else {
                break
            }
        }
    }

    @Synchronized
    fun isRejected(word: String): Boolean = word.lowercase().trim() in rejected

    fun canAutoCorrect(
        typed: String,
        candidate: SpellCorrectionCandidate?,
        isEligibleContext: Boolean,
    ): SpellCorrectionCandidate? {
        if (!isEligibleContext || candidate == null) return null
        if (!EnglishAutoCorrect.isEligibleWord(typed)) return null
        if (isRejected(typed)) return null
        if (candidate.word.equals(typed, ignoreCase = true)) return null
        return candidate
    }
}
