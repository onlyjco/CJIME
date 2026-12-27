package com.kingzcheung.xime.clipboard

import android.content.SharedPreferences

internal const val CLIPBOARD_TABS_ORDER_KEY = "clipboard_tabs_order"
internal const val CLIPBOARD_HIDDEN_TABS_KEY = "clipboard_hidden_tabs"

/** 剪贴板顶部栏的内置分类标签。 */
sealed interface ClipboardTab {
    val key: String
    val label: String

    data class Category(val filter: ClipboardFilter) : ClipboardTab {
        override val key: String get() = filter.name
        override val label: String get() = filter.label
    }
}

/** 解析已保存的标签顺序：忽略无效或重复项，新枚举项追加到末尾。 */
internal fun normalizeClipboardTabOrder(savedOrder: String?): List<ClipboardFilter> {
    val defaults = ClipboardFilter.entries
    if (savedOrder.isNullOrBlank()) return defaults
    val byName = defaults.associateBy { it.name }
    val seen = LinkedHashSet<ClipboardFilter>()
    savedOrder.split(',').forEach { token ->
        byName[token.trim()]?.let { seen.add(it) }
    }
    defaults.forEach { seen.add(it) }
    return seen.toList()
}

/** 解析隐藏标签：始终保留「全部」，避免面板没有可用标签。 */
internal fun normalizeHiddenClipboardTabs(savedHidden: String?): Set<ClipboardFilter> {
    if (savedHidden.isNullOrBlank()) return emptySet()
    val byName = ClipboardFilter.entries.associateBy { it.name }
    return savedHidden.split(',')
        .mapNotNull { byName[it.trim()] }
        .filterNot { it == ClipboardFilter.ALL }
        .toSet()
}

internal fun resolveVisibleClipboardTabs(
    savedOrder: String?,
    savedHidden: String?,
): List<ClipboardTab> {
    val order = normalizeClipboardTabOrder(savedOrder)
    val hidden = normalizeHiddenClipboardTabs(savedHidden)
    val visible = order.filterNot { it in hidden }.map { ClipboardTab.Category(it) }
    return visible.ifEmpty { listOf(ClipboardTab.Category(ClipboardFilter.ALL)) }
}

internal fun readClipboardTabOrder(prefs: SharedPreferences): List<ClipboardFilter> =
    normalizeClipboardTabOrder(prefs.getString(CLIPBOARD_TABS_ORDER_KEY, null))

internal fun readHiddenClipboardTabs(prefs: SharedPreferences): Set<ClipboardFilter> =
    normalizeHiddenClipboardTabs(prefs.getString(CLIPBOARD_HIDDEN_TABS_KEY, null))

internal fun writeClipboardTabOrder(prefs: SharedPreferences, order: List<ClipboardFilter>) {
    val normalized = normalizeClipboardTabOrder(order.joinToString(",") { it.name })
    prefs.edit().putString(CLIPBOARD_TABS_ORDER_KEY, normalized.joinToString(",") { it.name }).apply()
}

internal fun writeHiddenClipboardTabs(prefs: SharedPreferences, hidden: Set<ClipboardFilter>) {
    val normalized = hidden.filterNot { it == ClipboardFilter.ALL }
    prefs.edit().putString(CLIPBOARD_HIDDEN_TABS_KEY, normalized.joinToString(",") { it.name }).apply()
}

internal fun clipboardTabs(): List<ClipboardTab> =
    ClipboardFilter.entries.map { ClipboardTab.Category(it) }

internal fun clipboardTabs(prefs: SharedPreferences): List<ClipboardTab> =
    resolveVisibleClipboardTabs(
        prefs.getString(CLIPBOARD_TABS_ORDER_KEY, null),
        prefs.getString(CLIPBOARD_HIDDEN_TABS_KEY, null),
    )

internal fun List<ClipboardTab>.resolve(current: ClipboardTab): ClipboardTab =
    firstOrNull { it.key == current.key } ?: first()

internal fun List<ClipboardTab>.afterSwipe(current: ClipboardTab, delta: Int): ClipboardTab {
    val index = indexOfFirst { it.key == current.key }.coerceAtLeast(0)
    return this[(index + delta).coerceIn(0, lastIndex)]
}
