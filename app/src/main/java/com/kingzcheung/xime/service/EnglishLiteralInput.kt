package com.kingzcheung.xime.service

import android.content.Context
import android.text.TextUtils
import android.view.inputmethod.InputConnection
import com.kingzcheung.xime.settings.SettingsPreferences

/** a–z typed straight into the editor; on a [com.kingzcheung.xime.settings.LetterLanguage] keyboard also its [extraLetters] (ñ, ä, é, й…). */
internal fun isDirectLetter(key: String, extraLetters: String): Boolean = key.length == 1 &&
    (key[0] in 'a'..'z' || key[0] in 'A'..'Z' || key[0] in extraLetters)

/** 打单词时接在词里的撇号（what's、don't、l'eau）。 */
internal const val WORD_APOSTROPHE = "'"

/** 马来语叠词（kanak-kanak、rama-rama）中间的连字符。 */
internal const val WORD_HYPHEN = "-"

/**
 * 撇号算进正在打的词：英文和西、德、法、意、马来语，光标前是这个词的字母时（刚打过 ' 不算，连点两下第二个照旧是标点）。
 * 俄语、韩语、越南语不用撇号，中文、日语不走这里。
 */
internal fun apostropheJoinsWord(language: com.kingzcheung.xime.settings.InputLanguage, pending: String): Boolean =
    pending.lastOrNull()?.isLetter() == true && (language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH ||
        com.kingzcheung.xime.settings.LetterLanguage.of(language).let {
            it != null && it != com.kingzcheung.xime.settings.LetterLanguage.RUSSIAN &&
                it != com.kingzcheung.xime.settings.LetterLanguage.KOREAN &&
                it != com.kingzcheung.xime.settings.LetterLanguage.VIETNAMESE
        })

/**
 * 接进正在打的词的符号：撇号见 [apostropheJoinsWord]；连字符只在马来语（叠词 kanak-kanak 很多，打了 kanak- 补全接着出 kanak-kanak），
 * 同样要光标前是这个词的字母。
 */
internal fun markJoinsWord(mark: String, language: com.kingzcheung.xime.settings.InputLanguage, pending: String): Boolean = when (mark) {
    WORD_APOSTROPHE -> apostropheJoinsWord(language, pending)
    WORD_HYPHEN -> language == com.kingzcheung.xime.settings.InputLanguage.MALAY && pending.lastOrNull()?.isLetter() == true
    else -> false
}

/** English letters are literal editor input, never a request to the Chinese decoder. */
internal fun commitEnglishLetter(
    state: CandidateState,
    key: String,
    shifted: Boolean,
    replaceSupported: () -> Boolean,
    /** 光标紧跟刚滑行上屏的词：这个字母开始新词，前面补空格。 */
    afterGlide: Boolean = false,
    /** 「智能联想」开着：打的词给补全；关着时候选栏什么都不放，见 [showsTypedEnglishWord]。 */
    completionOn: Boolean = true,
    commit: (String) -> Boolean,
): CandidateState? {
    // 撇号、马来语的连字符（[markJoinsWord]）也像字母一样接进当前词，补全按整个词找。
    require(key.length == 1 && (key[0].isLetter() || key == WORD_APOSTROPHE || key == WORD_HYPHEN))
    // ß 没有单个大写字母（uppercase 是 SS）：Shift 时照旧打 ß。
    val text = if (shifted) key.uppercase().takeIf { it.length == 1 } ?: key else key.lowercase()
    if (!commit(if (afterGlide) " $text" else text)) return null
    val supportsCompletion = replaceSupported()
    val pending = (if (afterGlide) "" else state.pendingEnglishText) + text
    return state.copy(
        inputText = "", preeditText = "", isComposing = false,
        candidates = emptyList(), candidateComments = emptyList(), candidateActions = emptyList(),
        pendingEnglishText = pending, glidedWord = "",
        // Keep matching suggestions (or hold the previous list when none match yet, e.g. spell correction)
        // until the async result arrives so the candidate bar does not flash empty between keystrokes.
        associationCandidates = if (!afterGlide && state.pendingEnglishText.isNotEmpty() && supportsCompletion && completionOn &&
            !EmailSuffixes.isSuggestionList(state.associationCandidates)) {
            state.associationCandidates.filter { it.startsWith(pending, ignoreCase = true) }
                .ifEmpty { state.associationCandidates }
        } else emptyList(),
        englishReplaceSupported = supportsCompletion,
        englishCompletionOff = !completionOn,
        englishCompletionUpdating = false,
        englishAutoCorrectionWord = null,
        englishCorrectionWords = emptySet(),
        hasNextPage = false, hasPrevPage = false, isShowingRecentClipboard = false,
    )
}

/**
 * 英文直输模式下首字母是自动大写打出来的，记词时首字母还原成小写（Xyzw 记 xyzw），
 * 免得句中再打时也给大写；后面还有别的大写字母（McDonald、NASA）是自己打的，照原样记。
 */
internal fun spellingWithoutAutoCap(input: String): String =
    if (input.length > 1 && input[0].isUpperCase() && input.drop(1).none { it.isUpperCase() })
        input.replaceFirstChar { it.lowercaseChar() } else input

/**
 * 英文单词方案（Rime 方案 cyime_english）：字母先进组字区，从候选里选词上屏，
 * 「首字母大写」「选词后自动加空格」「标点后自动加空格」这些英文开关同样要管（#311）。
 */
internal fun typesEnglishWords(profile: com.kingzcheung.xime.settings.InputProfile, asciiMode: Boolean): Boolean =
    !asciiMode && profile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH &&
        profile.scheme == com.kingzcheung.xime.settings.InputScheme.WORDS

/** 英文单词方案选词后自动加的空格只跟在词后面：候选里没有字母（标点、数字、符号）不加。 */
internal fun takesWordsAutoSpace(text: String): Boolean = text.isNotEmpty() && text.any { it.isLetter() } && !text.last().isWhitespace()

/** 「首字母大写」：英文和西、德、法、意、俄语键盘共用这一个开关（键名沿用英文时的旧名，已有的开关状态不变）。 */
internal const val ENGLISH_SENTENCE_CAPS = "english_sentence_caps"

/**
 * Ask the editor about the real insertion point, including text the user moved into or selected.
 * [wordStart]：光标前不是正在打的词，才再看一眼光标前是不是 ¿ ¡ « „ 这些句首开头符号（打到词中间不多读输入框）。
 */
internal fun englishSentenceStart(context: Context, connection: InputConnection?, wordStart: Boolean = false): Boolean {
    if (!SettingsPreferences.getPrefsPublic(context).getBoolean(ENGLISH_SENTENCE_CAPS, false)) return false
    val sentences = TextUtils.CAP_MODE_SENTENCES
    return try {
        // TextUtils returns CAP_MODE_WORDS at the start of a paragraph even when only
        // sentences were requested. Requesting both would also capitalize ordinary words.
        val mode = connection?.getCursorCapsMode(sentences) ?: 0
        mode and (sentences or TextUtils.CAP_MODE_WORDS) != 0 ||
            wordStart && connection != null && sentenceStartsAfterOpener(connection.getTextBeforeCursor(OPENER_CONTEXT, 0))
    } catch (_: RuntimeException) {
        false // Some editors close their connection while switching fields.
    }
}

/** 句首可以先打的开头符号：西班牙语 ¿ ¡，法、俄语 « ‹，德语 „，英文 “ ‘。系统只跳过 " ' ( [ {，跳不过这些。 */
private const val SENTENCE_OPENERS = "¿¡«‹„“‘\"'([{"
private const val SENTENCE_CLOSERS = "\"')]}»›”’"
private const val OPENER_CONTEXT = 32

/**
 * 光标紧跟句首开头符号（«Привет、¿Qué、„Hallo）：把这些符号去掉后按系统同一套规则看是不是句首，
 * 即输入框开头、换行后，或 . ? ! （后面可跟引号、括号）再加空格之后；a.m. 这类缩写的点不算句末。
 */
internal fun sentenceStartsAfterOpener(before: CharSequence?): Boolean {
    if (before == null || before.isEmpty() || before.last() !in SENTENCE_OPENERS) return false
    var i = before.length
    while (i > 0 && before[i - 1] in SENTENCE_OPENERS) i--
    var j = i
    while (j > 0 && (before[j - 1] == ' ' || before[j - 1] == '\t')) j--
    // 读到的这一段全是开头符号和空格：要么是输入框开头，要么前面更远处还有字，按读到的长度判断。
    if (j == 0) return before.length < OPENER_CONTEXT
    if (before[j - 1] == '\n') return true
    if (i == j) return false // 开头符号紧贴着前面的字（a¿）：不是新句子。
    while (j > 0 && before[j - 1] in SENTENCE_CLOSERS) j--
    if (j == 0) return false
    val end = before[j - 1]
    if (end == '?' || end == '!') return true
    if (end != '.') return false
    // 和系统一样：点前面的词里还有点（a.m.、e.g.）是缩写，不算句末。
    var k = j - 2
    while (k >= 0 && before[k].isLetter()) k--
    return k < 0 || before[k] != '.'
}

internal data class AutoCapSuppressionAnchor(
    val sessionId: Long,
    val beforeContext: String,
    val afterContext: String,
    val selectionStart: Int?,
    /** 刚发送异步 DEL 时记录删前上下文，避免宿主延迟到达的删前选区回调提前解除压制。 */
    val pendingPreDeleteBefore: String? = null,
)

/**
 * 英文句首自动大写压制状态（方案 A，所见即所得）：
 * - 在句首删掉大写字母（无论自动大写还是手动 Shift 打出）或手动点掉自动点亮的 Shift 后，
 *   立即压制当前位置自动大写并回落键盘小写视觉；
 * - 只有真实输入字符、切换输入框会话，或光标真正移动到别处/周边文本发生变化时才解除；
 *   空输入框点击或原地拖动光标摇杆（偏移与周边文本均未变）不复活自动大写。
 */
internal class EnglishAutoCapSuppression {
    @Volatile
    private var anchor: AutoCapSuppressionAnchor? = null

    @Synchronized
    fun suppress(sessionId: Long, beforeContext: String, afterContext: String, selectionStart: Int?) {
        anchor = AutoCapSuppressionAnchor(
            sessionId = sessionId,
            beforeContext = beforeContext.takeLast(32),
            afterContext = afterContext.take(16),
            selectionStart = selectionStart?.takeIf { it >= 0 },
            pendingPreDeleteBefore = null,
        )
    }

    @Synchronized
    fun suppressAfterDelete(
        sessionId: Long,
        preDeleteBefore: String,
        postDeleteBefore: String,
        afterContext: String,
        postSelectionStart: Int?,
    ) {
        anchor = AutoCapSuppressionAnchor(
            sessionId = sessionId,
            beforeContext = postDeleteBefore.takeLast(32),
            afterContext = afterContext.take(16),
            selectionStart = postSelectionStart?.takeIf { it >= 0 },
            pendingPreDeleteBefore = preDeleteBefore.takeLast(32),
        )
    }

    @Synchronized
    fun clear() {
        anchor = null
    }

    @Synchronized
    fun isSuppressed(sessionId: Long): Boolean {
        val current = anchor ?: return false
        if (current.sessionId != sessionId) {
            anchor = null
            return false
        }
        return true
    }

    @Synchronized
    fun onSelectionUpdate(
        sessionId: Long,
        newSelStart: Int,
        newSelEnd: Int,
        beforeContext: String?,
        afterContext: String?,
    ) {
        val current = anchor ?: return
        if (current.sessionId != sessionId || newSelStart != newSelEnd) {
            anchor = null
            return
        }
        val clippedBefore = beforeContext?.takeLast(32)
        val clippedAfter = afterContext?.take(16)
        if (current.pendingPreDeleteBefore != null && clippedBefore != null) {
            if (clippedBefore == current.pendingPreDeleteBefore) {
                // 宿主尚未处理完刚刚发出的 DEL，忽略删前延迟回调。
                return
            }
            if (clippedBefore == current.beforeContext && (clippedAfter == null || clippedAfter == current.afterContext)) {
                anchor = current.copy(
                    selectionStart = newSelStart.takeIf { it >= 0 } ?: current.selectionStart,
                    pendingPreDeleteBefore = null,
                )
                return
            }
            anchor = null
            return
        }
        if (clippedBefore != null && clippedBefore != current.beforeContext) {
            anchor = null
            return
        }
        if (clippedAfter != null && clippedAfter != current.afterContext) {
            anchor = null
            return
        }
        if (current.selectionStart != null && newSelStart >= 0 && newSelStart != current.selectionStart) {
            anchor = null
            return
        }
        if (current.selectionStart == null && newSelStart >= 0) {
            anchor = current.copy(selectionStart = newSelStart)
        }
    }
}

/** 删掉光标前一个大写字母后，剩余文本是否仍落在句首位置（空、换行、空白或句首开头符号）。 */
internal fun isPostDeleteSentenceStartBoundary(postBefore: String): Boolean =
    postBefore.isEmpty() || postBefore.last().isWhitespace() || postBefore.last() in SENTENCE_OPENERS
