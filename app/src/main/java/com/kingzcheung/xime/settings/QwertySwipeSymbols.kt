package com.kingzcheung.xime.settings

import android.content.Context

/**
 * 角标默认是固定字符，印什么上屏什么；打开了「跟随全角半角」的格子按全角或半角换成对应写法（见 [width]）。
 * 中文：上角标是数字和常用全角符号，下角标是半角符号；英文上角标同位置换半角，下角标放补充符号。
 * 26 键角标与单键「跟随全角半角」统一共用一套配置，不再因开关数字行或隐藏单边角标而切换独立符号表。
 */
internal object QwertySwipeSymbols {
    val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    val keys = rows.joinToString("")
    private fun preset(vararg values: String) = keys.map(Char::toString).zip(values.toList()).toMap()
    // 中文默认 26 键角标预设（仅作未自定义键位的回退预设，不改动老用户已保存的个人覆盖）。
    val up = preset(
        "1", "2", "3", "4", "5", "6", "7", "8", "9", "0",
        "｀", "～", "×", "—", "：", "“", "【", "】", "｜",
        "‐", "+", "：", "！", "《", "》", "？")
    val down = preset(
        "！", "@", "#", "$", "%", "^", "&", "*", "（", "）",
        "～", "~", "÷", "_", "；", "‘", "[", "]", "\\",
        "—", "=", "；", "＆", "<", ">", "/")
    // 英文上角标和中文同一位置，换成对应的半角（没有半角的 … · ¥ 照旧）：中文上滑哪个，英文同一个键就是它的半角。
    val englishUp = preset(
        "1", "2", "3", "4", "5", "6", "7", "8", "9", "0",
        "`", "~", "…", "-", "(", ")", "[", "]", "|",
        "!", "?", ":", ";", "<", ">", "\\")
    // 英文下角标作补充：中文下角标里不和上角标重复的留在原位，其余换成不常用符号（用户 10-19 定）。
    val englishDown = preset(
        "!", "@", "#", "$", "%", "^", "&", "*", "(", ")",
        "≈", "+", "_", "'", "=", "|", "{", "}", "/",
        "\"", "`", "×", "÷", "≤", "≥", "°")
    val firstRowKeys: Set<String> = rows[0].map(Char::toString).toSet()

    /** 上方角标预设：无论是否开启数字行均共用同一套预设，不再随数字行切换。 */
    @Suppress("UNUSED_PARAMETER")
    fun up(english: Boolean, variant: CornerVariant): Map<String, String> =
        if (english) englishUp else up
    /** 下方角标预设：无论是否开启数字行均共用同一套预设。 */
    @Suppress("UNUSED_PARAMETER")
    fun down(english: Boolean, variant: CornerVariant): Map<String, String> =
        if (english) englishDown else down
    fun up(english: Boolean, numberRow: Boolean = false) = up(english, CornerVariant.BOTH)
    fun down(english: Boolean, numberRow: Boolean = false) = down(english, CornerVariant.BOTH)

    // 「跟随全角半角」：一格符号有全角、半角两种写法时可以打开，全角时出全角那个，半角时出半角那个（键上印的跟着换）。
    // 对应关系照用户自己的上下角标配对（— 对 _，、对 /）；没有另一种写法的符号（… @ # 等）不变。
    private val toHalf = mapOf("，" to ",", "。" to ".", "！" to "!", "？" to "?", "：" to ":", "；" to ";", "（" to "(", "）" to ")",
        "【" to "[", "】" to "]", "《" to "<", "》" to ">", "、" to "/", "～" to "~", "｀" to "`", "｜" to "|", "—" to "_",
        "“" to "\"", "”" to "\"", "‘" to "'", "’" to "'", "￥" to "$", "「" to "{", "」" to "}")
    private val toFull = mapOf("," to "，", "." to "。", "!" to "！", "?" to "？", ":" to "：", ";" to "；", "(" to "（", ")" to "）",
        "[" to "【", "]" to "】", "<" to "《", ">" to "》", "/" to "、", "\\" to "、", "~" to "～", "`" to "｀", "|" to "｜", "_" to "—",
        "\"" to "“", "'" to "‘", "$" to "￥", "{" to "「", "}" to "」", "^" to "…")
    fun hasWidthPair(text: String) = text in toHalf || text in toFull
    /** [text] 在全角（[full]）或半角时的写法；没有另一种写法的原样返回。 */
    fun width(text: String, full: Boolean): String = (if (full) toFull[text] else toHalf[text]) ?: text
    /** 统一双角标方案默认全不自动跟随全半角，完全由用户手动开关。 */
    @Suppress("UNUSED_PARAMETER")
    fun followPreset(english: Boolean, variant: CornerVariant): Set<String> = emptySet()
    private fun followKey(english: Boolean, variant: CornerVariant) = "qwerty_symbol_follow_${if (english) "en" else "zh"}_${variant.id}"
    /** 用户改过的「跟随全角半角」：格子 → 开或关；没改过的格子照 [followPreset]。 */
    fun loadFollows(context: Context, english: Boolean, variant: CornerVariant): Map<String, Boolean> =
        SettingsPreferences.getPrefsPublic(context).getStringSet(followKey(english, variant), null).orEmpty()
            .mapNotNull { entry -> entry.split('=').takeIf { it.size == 2 }?.let { it[0] to (it[1] == "1") } }.toMap()
    fun follows(english: Boolean, variant: CornerVariant, overrides: Map<String, Boolean>): Set<String> =
        if (english) emptySet() else followPreset(english, variant) - overrides.filterValues { !it }.keys + overrides.filterValues { it }.keys

    // 2026-10-12 至 10-16 的预设：首次换成固定字符预设时，把当时看到的中文角标另存一份。
    private val v1012Up = preset(
        "1", "2", "3", "4", "5", "6", "7", "8", "9", "0",
        "`", "=", "…", "—", "√", "、", "[", "]", "\\",
        "'", "\"", ":", ";", "<", ">", "?")
    private val v1012Down = preset(
        "!", "@", "#", "$", "%", "^", "&", "*", "(", ")",
        "~", "¥", "·", "_", "°", "！", "{", "}", "|",
        "+", "-", "×", "÷", ",", ".", "/")
    const val COMMA_KEY = "comma"
    const val PERIOD_KEY = "period"
    const val BOTTOM_PUNCT_TAP = "tap"
    const val BOTTOM_PUNCT_UP = "up"
    const val BOTTOM_PUNCT_DOWN = "down"
    const val BOTTOM_PUNCT_TAP_ACTION = "tap_action"
    const val BOTTOM_PUNCT_TAP_LABEL = "tap_label"
    val bottomPunctuationKeys = listOf(COMMA_KEY, PERIOD_KEY)
    val bottomPunctuationFields = listOf(
        BOTTOM_PUNCT_TAP,
        BOTTOM_PUNCT_UP,
        BOTTOM_PUNCT_DOWN,
        BOTTOM_PUNCT_TAP_ACTION,
        BOTTOM_PUNCT_TAP_LABEL,
    )

    fun bottomPunctuationKeyIds(key: String): Set<String> =
        bottomPunctuationFields.map { "$it.$key" }.toSet()

    fun bottomPunctuationTapText(key: String, defaultText: String, overrides: Map<String, String>): String =
        overrides["$BOTTOM_PUNCT_TAP.$key"]?.takeIf { it.isNotEmpty() } ?: defaultText

    fun resolvedBottomPunctuationTapAction(key: String, defaultText: String, overrides: Map<String, String>): NumberRowAction {
        val parsed = NumberRowBindings.parseAction(overrides["$BOTTOM_PUNCT_TAP_ACTION.$key"])
        return if (parsed != NumberRowAction.None) parsed
        else NumberRowAction.Text(bottomPunctuationTapText(key, defaultText, overrides))
    }

    fun resolvedBottomPunctuationTapLabel(key: String, overrides: Map<String, String>): String? =
        overrides["$BOTTOM_PUNCT_TAP_LABEL.$key"]?.trim()?.takeIf { it.isNotEmpty() }

    fun resolvedBottomPunctuationDisplayLabel(key: String, defaultText: String, overrides: Map<String, String>): String {
        val action = resolvedBottomPunctuationTapAction(key, defaultText, overrides)
        val fallback = bottomPunctuationTapText(key, defaultText, overrides)
        return NumberRowBindings.compactKeycapLabel(action, fallback, resolvedBottomPunctuationTapLabel(key, overrides))
    }

    fun hasBottomPunctuationActionOverride(key: String, overrides: Map<String, String>): Boolean =
        !overrides["$BOTTOM_PUNCT_TAP_ACTION.$key"].isNullOrEmpty()

    fun withBottomPunctuationTapAction(overrides: Map<String, String>, key: String, action: NumberRowAction): Map<String, String> {
        val next = overrides.toMutableMap()
        val tapKey = "$BOTTOM_PUNCT_TAP.$key"
        val actionKey = "$BOTTOM_PUNCT_TAP_ACTION.$key"
        val labelKey = "$BOTTOM_PUNCT_TAP_LABEL.$key"
        when (action) {
            NumberRowAction.None -> {
                next.remove(actionKey)
                next.remove(labelKey)
            }
            is NumberRowAction.Text -> {
                next.remove(actionKey)
                next.remove(labelKey)
                if (action.text.isEmpty()) next.remove(tapKey) else next[tapKey] = action.text
            }
            is NumberRowAction.LaunchApp -> {
                next.remove(labelKey)
                val encoded = NumberRowBindings.encodeAction(action)
                if (encoded != null) next[actionKey] = encoded else next.remove(actionKey)
            }
            is NumberRowAction.KeyAction, is NumberRowAction.ToolbarAction -> {
                val encoded = NumberRowBindings.encodeAction(action)
                if (encoded != next[actionKey]) next.remove(labelKey)
                if (encoded != null) next[actionKey] = encoded else next.remove(actionKey)
            }
        }
        return next.toMap()
    }

    /** 底排标点（逗号/句号）自定义作用域：中文、英文、日语独立存储，互不串台。 */
    enum class BottomPunctuationScope(val prefTag: String, val label: String) {
        ZH("zh", "中文"),
        EN("en", "英文"),
        JA("ja", "日语"),
    }

    private fun bottomPunctuationPrefKey(scope: BottomPunctuationScope, id: String) =
        "qwerty_bottom_punct_${scope.prefTag}_$id"

    fun loadBottomPunctuation(context: Context, scope: BottomPunctuationScope): Map<String, String> {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        return buildMap {
            for (key in bottomPunctuationKeys) for (field in bottomPunctuationFields) {
                val id = "$field.$key"
                val prefKey = bottomPunctuationPrefKey(scope, id)
                if (prefs.contains(prefKey)) put(id, prefs.getString(prefKey, "").orEmpty())
            }
        }
    }

    fun loadBottomPunctuation(context: Context, english: Boolean): Map<String, String> =
        loadBottomPunctuation(context, if (english) BottomPunctuationScope.EN else BottomPunctuationScope.ZH)

    fun saveBottomPunctuation(context: Context, scope: BottomPunctuationScope, values: Map<String, String>) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        for (key in bottomPunctuationKeys) for (field in bottomPunctuationFields) {
            val id = "$field.$key"
            val prefKey = bottomPunctuationPrefKey(scope, id)
            val value = values[id]
            if (value == null) edit.remove(prefKey) else edit.putString(prefKey, value)
        }
        check(edit.commit()) { "无法保存底排标点符号设置" }
        KeysConfigHelper.loadConfig(context)
    }

    fun saveBottomPunctuation(context: Context, english: Boolean, values: Map<String, String>) =
        saveBottomPunctuation(context, if (english) BottomPunctuationScope.EN else BottomPunctuationScope.ZH, values)

    private fun prefix(english: Boolean, variant: CornerVariant = CornerVariant.BOTH) =
        "qwerty_symbols_${if (english) "en" else "zh"}_" + if (variant.id.isEmpty()) "" else "${variant.id}:"

    private const val VERSIONS_KEY = "qwerty_symbol_versions"
    /** 英文26键自己的版本表，和中文分开存，两边的版本列表互不混入。 */
    private const val ENGLISH_VERSIONS_KEY = "qwerty_symbol_versions_en"
    private fun versionsKey(english: Boolean) = if (english) ENGLISH_VERSIONS_KEY else VERSIONS_KEY
    private const val RECORD = '\u001E'
    private const val FIELD = '\u001F'
    /** 一个版本的 52 个位置：先全部上方，再全部下方。 */
    val slotIds: List<String> get() = listOf("up", "down").flatMap { direction -> keys.map { "$direction.$it" } }

    /** 用户另存的整套角标，按保存顺序；[english] 为 true 时是英文26键的版本。 */
    fun versions(context: Context, english: Boolean = false): Map<String, Map<String, String>> {
        val raw = SettingsPreferences.getPrefsPublic(context).getString(versionsKey(english), null).orEmpty()
        val ids = slotIds
        return raw.split(RECORD).mapNotNull { record ->
            val fields = record.split(FIELD)
            if (fields.size != ids.size + 1 || fields[0].isEmpty()) null
            else fields[0] to ids.zip(fields.drop(1)).toMap()
        }.toMap(LinkedHashMap<String, Map<String, String>>())
    }

    fun saveVersion(context: Context, name: String, values: Map<String, String>, english: Boolean = false) =
        writeVersions(context, versions(context, english) + (versionName(name) to values), english)

    fun deleteVersion(context: Context, name: String, english: Boolean = false) =
        writeVersions(context, versions(context, english) - name, english)

    fun versionName(name: String) = name.filter { it != RECORD && it != FIELD }.trim()

    private fun writeVersions(context: Context, all: Map<String, Map<String, String>>, english: Boolean = false) {
        val ids = slotIds
        val raw = all.entries.joinToString(RECORD.toString()) { (name, values) ->
            (listOf(name) + ids.map { values[it].orEmpty().filter { c -> c != RECORD && c != FIELD } })
                .joinToString(FIELD.toString())
        }
        check(SettingsPreferences.getPrefsPublic(context).edit().putString(versionsKey(english), raw).commit()) { "无法保存布局版本" }
    }

    fun load(context: Context, english: Boolean, variant: CornerVariant = CornerVariant.BOTH): Map<String, String> {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val prefix = prefix(english, variant)
        return buildMap {
            // buildMap has its own empty `keys`; qualify the fixed alphabet explicitly.
            for (key in QwertySwipeSymbols.keys) for (direction in listOf("up", "down")) {
                val id = "$direction.$key"
                if (prefs.contains(prefix + id)) put(id, prefs.getString(prefix + id, "").orEmpty())
            }
        }
    }

    const val ENGLISH_FOLLOW_ZH_KEY = "qwerty_en_follow_zh_corners"

    fun isEnglishFollowChinese(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).getBoolean(ENGLISH_FOLLOW_ZH_KEY, false)

    fun setEnglishFollowChinese(context: Context, enabled: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit().putBoolean(ENGLISH_FOLLOW_ZH_KEY, enabled).apply()
        KeysConfigHelper.loadConfig(context)
    }

    /** 将中文角标符号转换为英文半角对应字符（保留无半角对应项与长横杠区别）。 */
    fun toEnglishHalfWidth(text: String): String {
        if (text.isEmpty()) return text
        return buildString(text.length) {
            for (c in text) {
                when (c) {
                    '，' -> append(',')
                    '。' -> append('.')
                    '！' -> append('!')
                    '？' -> append('?')
                    '：' -> append(':')
                    '；' -> append(';')
                    '（' -> append('(')
                    '）' -> append(')')
                    '【', '〔' -> append('[')
                    '】', '〕' -> append(']')
                    '《', '〈' -> append('<')
                    '》', '〉' -> append('>')
                    '、' -> append('/')
                    '～' -> append('~')
                    '｀' -> append('`')
                    '｜' -> append('|')
                    '“', '”' -> append('"')
                    '‘', '’' -> append('\'')
                    '＆' -> append('&')
                    '￥' -> append('$')
                    '「' -> append('{')
                    '」' -> append('}')
                    '‐', '－' -> append('-')
                    else -> append(c)
                }
            }
        }
    }

    /**
     * 一键将当前中文 26 键角标、滑动功能动作与底排标点同步到英文 26 键。
     * [convertToHalfWidth] 为 true 时自动将中文全角符号转为半角对应写法。
     */
    fun syncChineseToEnglish(context: Context, variant: CornerVariant, convertToHalfWidth: Boolean) {
        val zhValues = KeysConfigHelper.qwertySymbolEditorValues(context, english = false, variant = variant)
        val mappedValues = if (convertToHalfWidth) {
            zhValues.mapValues { (_, v) -> toEnglishHalfWidth(v) }
        } else {
            zhValues
        }
        val zhSwipes = LetterSwipeBindings.load(context, english = false)
        save(context, english = true, values = mappedValues, swipes = zhSwipes, variant = variant)
        val zhBottom = loadBottomPunctuation(context, english = false)
        if (zhBottom.isNotEmpty()) {
            val mappedBottom = if (convertToHalfWidth) {
                zhBottom.mapValues { (k, v) ->
                    if (k.startsWith("$BOTTOM_PUNCT_TAP.") || k.startsWith("$BOTTOM_PUNCT_UP.") || k.startsWith("$BOTTOM_PUNCT_DOWN.")) {
                        toEnglishHalfWidth(v)
                    } else {
                        v
                    }
                }
            } else {
                zhBottom
            }
            saveBottomPunctuation(context, english = true, values = mappedBottom)
        }
    }

    /** [follows] 不为 null 时一并写入这一套里改过的「跟随全角半角」（格子 → 开或关）。 */
    fun save(context: Context, english: Boolean, values: Map<String, String>, swipes: Map<String, String>? = null,
        variant: CornerVariant = CornerVariant.BOTH, follows: Map<String, Boolean>? = null) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        val prefix = prefix(english, variant)
        for (key in keys) for (direction in listOf("up", "down")) {
            val id = "$direction.$key"
            val value = values[id]
            if (value == null) edit.remove(prefix + id) else edit.putString(prefix + id, value)
        }
        if (swipes != null) edit.putStringSet(LetterSwipeBindings.key(english),
            swipes.map { (slot, value) -> "$slot\t$value" }.toSet())
        if (follows != null) edit.putStringSet(followKey(english, variant),
            follows.map { (id, on) -> "$id=${if (on) 1 else 0}" }.toSet())
        check(edit.commit()) { "无法保存符号设置" }
        KeysConfigHelper.loadConfig(context)
    }

    /**
     * [variant] 是键盘现在的情形（开没开数字行、显示哪边角标），[overrides] 是这一套里用户改过的格子。
     * [fullWidth] 不为 null 时，[follows] 里的格子按全角或半角换成对应写法；null（设置页）时给出存着的原样。
     */
    fun apply(key: String, original: KeyGestureConfig?, overrides: Map<String, String>,
        custom: KeyGestureConfig?, english: Boolean = false, numberRow: Boolean = false,
        variant: CornerVariant = CornerVariant.BOTH,
        follows: Set<String> = emptySet(), fullWidth: Boolean? = null): KeyGestureConfig? {
        if (key !in up) return original
        fun gesture(direction: String, preset: String, configured: GestureDef?): GestureDef {
            val override = overrides["$direction.$key"]
            if (override == null && configured != null) return configured
            val stored = override ?: preset
            val value = if (fullWidth != null && "$direction.$key" in follows) width(stored, fullWidth) else stored
            return GestureDef(label = value, value = value,
                display = if (direction == "up") original?.swipeUp?.display ?: DisplayMode.BOTH else DisplayMode.BOTH,
                action = if (value.isEmpty()) com.kingzcheung.xime.keyboard.GestureAction.NONE
                    else com.kingzcheung.xime.keyboard.GestureAction.COMMIT)
        }
        return (original ?: KeyGestureConfig()).copy(
            swipeUp = gesture("up", up(english, variant).getValue(key), custom?.swipeUp),
            swipeDown = gesture("down", down(english, variant).getValue(key), custom?.swipeDown))
    }
}

/**
 * 26 键角标统一共用一套配置（[BOTH]）；数字行开关与上下角标显示开关均不再切换独立符号表。
 */
internal enum class CornerVariant(val id: String, val numberRow: Boolean, val showsUp: Boolean = true, val showsDown: Boolean = true) {
    BOTH("", false);

    val label: String get() = "通用"

    companion object {
        @Suppress("UNUSED_PARAMETER")
        fun of(numberRow: Boolean = false, up: Boolean = true, down: Boolean = true): CornerVariant = BOTH

        @Suppress("UNUSED_PARAMETER")
        fun displayLabel(numberRow: Boolean, showUp: Boolean, showDown: Boolean): String = when {
            showUp && showDown -> "上下角标都显示"
            showUp -> "仅显示上角标"
            showDown -> "仅显示下角标"
            else -> "上下角标均隐藏"
        }
    }
}
