package com.kingzcheung.xime.settings

import android.content.Context

internal object LetterSwipeBindings {
    const val CHINESE = "letter_swipes_zh"
    const val CHINESE_SCOPED = "letter_swipes_zh_scoped"
    const val ENGLISH = "letter_swipes_en"
    val directions = mapOf("left" to "左滑", "right" to "右滑", "up" to "上滑", "down" to "下滑")
    val actions = mapOf(
        "undo" to "撤销", "select_all" to "全选", "copy" to "复制", "cut" to "剪切", "paste" to "粘贴",
        "clipboard" to "展开/收起剪贴板", "favorites" to "展开/收起常用语",
        "home" to "段首", "end" to "段尾",
        "doc_start" to "文首", "doc_end" to "文尾",
        "select_paragraph_start" to "选到段首", "select_paragraph_end" to "选到段尾",
        "hide_keyboard" to "收起键盘", "expand_candidates" to "展开候选", "clear_candidates" to "清空候选",
        "delete" to "删除（退格）", "forward_delete" to "向后删除",
    )

    /** Z X C V 预设：上方角标那个方向分别撤销、剪切、复制、粘贴。 */
    val editPresetActions = mapOf("z" to "undo", "x" to "cut", "c" to "copy", "v" to "paste")

    fun key(english: Boolean) = if (english) ENGLISH else CHINESE

    /**
     * 九键 1～9 下方角标那一滑做的事（#297）：键是 "2.lower"，值是 [actions] 里的一个。默认空，照旧。
     * 上方角标那一滑是数字；下方角标往哪边滑见 [lowerDirection]（默认上滑，「反转上下滑方向」时下滑）。
     */
    const val T9 = "t9_swipes"
    val t9Digits = ('1'..'9').map { it.toString() }

    fun loadT9(context: Context): Map<String, String> =
        parseT9(SettingsPreferences.getPrefsPublic(context).getStringSet(T9, null).orEmpty())

    fun saveT9(context: Context, bindings: Map<String, String>) {
        SettingsPreferences.getPrefsPublic(context).edit().putStringSet(T9, encode(bindings.filterValues { it.isNotEmpty() })).apply()
    }

    internal fun parseT9(entries: Set<String>): Map<String, String> = buildMap {
        for (entry in entries) {
            val slot = entry.substringBefore('\t')
            val value = entry.substringAfter('\t', "")
            if (slot.substringBefore('.') in t9Digits && slot.substringAfter('.', "") == "lower" && value in actions) put(slot, value)
        }
    }

    /** 手指往哪边滑输入上方角标：默认下滑，「反转上下滑方向」打开时上滑。长按输入时这个方向空着，也用它。 */
    fun upperDirection(reverse: Boolean) = if (reverse) "up" else "down"
    fun lowerDirection(reverse: Boolean) = if (reverse) "down" else "up"

    fun label(value: String?): String? = value?.let { actions[it] ?: it.removePrefix("text:") }

    /** 键面上方、下方角标位置该写的动作名；那个方向没设动作时为 null，照常写符号。 */
    fun cornerLabels(bindings: Map<String, String>, letter: String, reverse: Boolean): Pair<String?, String?> {
        if (bindings.isEmpty()) return null to null
        val lower = letter.lowercase()
        return label(bindings["$lower.${upperDirection(reverse)}"]) to label(bindings["$lower.${lowerDirection(reverse)}"])
    }

    /** 键面上方、下方角标位置绑定的内置快捷动作 ID（自定义 text: 返回 null，按文字渲染）。 */
    fun cornerActionIds(bindings: Map<String, String>, letter: String, reverse: Boolean): Pair<String?, String?> {
        if (bindings.isEmpty()) return null to null
        val lower = letter.lowercase()
        val up = bindings["$lower.${upperDirection(reverse)}"]?.takeIf { it in actions }
        val down = bindings["$lower.${lowerDirection(reverse)}"]?.takeIf { it in actions }
        return up to down
    }

    /** 在 [current] 上套用 Z X C V 预设；这四个键在上方角标方向原来设的动作被替换，别的不动。 */
    fun withEditPreset(current: Map<String, String>, reverse: Boolean): Map<String, String> =
        current + editPresetActions.map { (letter, action) -> "$letter.${upperDirection(reverse)}" to action }

    /** 移除 Z X C V 预设绑定的四个方向动作（只删仍等于预设动作的槽位，保留用户自定义）。 */
    fun withoutEditPreset(current: Map<String, String>, reverse: Boolean): Map<String, String> {
        val dir = upperDirection(reverse)
        return current.filterNot { (slot, action) ->
            val letter = slot.substringBefore('.')
            slot == "$letter.$dir" && editPresetActions[letter] == action
        }
    }

    fun hasEditPreset(current: Map<String, String>, reverse: Boolean): Boolean =
        editPresetActions.all { (letter, action) -> current["$letter.${upperDirection(reverse)}"] == action }

    fun load(context: Context, english: Boolean, scope: String? = null): Map<String, String> {
        val cleanScope = scope?.trim()?.takeIf { it.isNotEmpty() }
        if (!english && cleanScope != null) {
            return loadAllScopedChinese(context)[cleanScope].orEmpty()
        }
        val prefs = SettingsPreferences.getPrefsPublic(context)
        return parse(prefs.getStringSet(key(english), null).orEmpty())
    }

    fun save(context: Context, english: Boolean, bindings: Map<String, String>, scope: String? = null) {
        val cleanScope = scope?.trim()?.takeIf { it.isNotEmpty() }
        if (!english && cleanScope != null) {
            val all = loadAllScopedChinese(context).toMutableMap()
            val cleaned = bindings.filterValues { it.isNotEmpty() }
            if (cleaned.isEmpty()) all.remove(cleanScope) else all[cleanScope] = cleaned
            SettingsPreferences.getPrefsPublic(context).edit()
                .putStringSet(CHINESE_SCOPED, encodeScoped(all))
                .apply()
            return
        }
        SettingsPreferences.getPrefsPublic(context).edit()
            .putStringSet(key(english), encode(bindings.filterValues { it.isNotEmpty() }))
            .apply()
    }

    fun loadAllScopedChinese(context: Context): Map<String, Map<String, String>> =
        parseScoped(SettingsPreferences.getPrefsPublic(context).getStringSet(CHINESE_SCOPED, null).orEmpty())

    internal fun parseScoped(entries: Set<String>): Map<String, Map<String, String>> {
        if (entries.isEmpty()) return emptyMap()
        val grouped = linkedMapOf<String, MutableSet<String>>()
        for (entry in entries) {
            val firstTab = entry.indexOf('\t')
            if (firstTab <= 0) continue
            val scope = entry.substring(0, firstTab).trim()
            if (scope.isEmpty()) continue
            grouped.getOrPut(scope) { linkedSetOf() }.add(entry.substring(firstTab + 1))
        }
        return grouped.mapValues { (_, raw) -> parse(raw) }.filterValues { it.isNotEmpty() }
    }

    private fun encodeScoped(all: Map<String, Map<String, String>>): Set<String> = buildSet {
        for ((scope, bindings) in all) {
            for ((slot, value) in bindings) {
                if (value.isNotEmpty()) add("$scope\t$slot\t$value")
            }
        }
    }

    internal fun parse(entries: Set<String>): Map<String, String> = buildMap {
        for (entry in entries) {
            val slot = entry.substringBefore('\t')
            val value = entry.substringAfter('\t', "")
            val keyPart = slot.substringBefore('.')
            val dirPart = slot.substringAfter('.', "")
            val validKey = keyPart.length in 1..2 && keyPart.all { it in 'a'..'z' }
            val validDir = if (keyPart.length == 2) (dirPart == "up" || dirPart == "down") else dirPart in directions
            if (validKey && validDir &&
                (value in actions || value.startsWith("text:") && value.length > 5)) put(slot, value)
        }
    }

    private fun encode(bindings: Map<String, String>): Set<String> =
        bindings.map { (slot, value) -> "$slot\t$value" }.toSet()
}
