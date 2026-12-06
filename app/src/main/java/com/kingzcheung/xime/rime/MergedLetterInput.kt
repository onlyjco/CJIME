package com.kingzcheung.xime.rime

import com.kingzcheung.xime.settings.CustomKeyboardLayouts
import com.kingzcheung.xime.settings.InputLayout

/** Uppercase is an internal ambiguous-key token; lowercase always means one exact letter. */
internal object MergedLetterInput {
    val groups = setOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "zx", "cv", "bn")

    fun activeGroupsFor(layout: InputLayout, schemaId: String): Collection<String> = when {
        layout == InputLayout.MERGED14 -> groups
        else -> CustomKeyboardLayouts.forSchema(schemaId)?.mergedGroups.orEmpty()
    }

    fun tapValue(
        group: String,
        configuredValue: String,
        enabled: Boolean,
        shifted: Boolean,
        activeGroups: Collection<String> = groups,
    ): String =
        if (enabled && !shifted && group in activeGroups && configuredValue == group.take(1)) group
        else if (shifted) configuredValue.uppercase() else configuredValue

    fun isGroup(
        value: String,
        enabled: Boolean,
        activeGroups: Collection<String> = groups,
    ): Boolean = enabled && value in activeGroups

    /** One untouched pair, or its explicitly chosen lowercase letter. No suffix or confirmed text is rewritten. */
    fun singleKeyGroup(
        input: String,
        caret: Int?,
        confirmed: Int,
        activeGroups: Collection<String> = groups,
    ): String? {
        val key = input.singleOrNull() ?: return null
        if (caret != 1 || confirmed != 0) return null
        return activeGroups.firstOrNull { key == it.first().uppercaseChar() || key in it }
    }
}
