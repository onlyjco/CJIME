package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.viewmodel.SchemaSwitchUiState

private val TRADITIONAL_ON_SWITCH_NAMES = setOf(
    "traditionalization",
    "zh_trad",
    "zh_hant",
    "s2t",
    "s2tw",
    "s2hk",
    "traditional",
)

private val SIMPLIFIED_ON_SWITCH_NAMES = setOf(
    "simplification",
    "zh_simp",
    "zh_hans",
    "t2s",
    "simplified",
)

private fun isTraditionalStateLabel(label: String): Boolean =
    label.contains("繁") || label.contains("正体") || label.contains("正體")

private fun isSimplifiedStateLabel(label: String): Boolean =
    label.contains("简") || label.contains("簡")

/**
 * 从外部方案声明的 Rime switches 中找出简繁切换开关：
 * 优先匹配常见命名（traditionalization / simplification / zh_trad / s2t 等），
 * 其次匹配 states 同时含简/繁标签的自定义开关名，保证外部导入双拼/音形方案不丢失简繁按钮。
 */
internal fun findExternalTraditionalSwitch(switches: List<SchemaSwitchUiState>): SchemaSwitchUiState? {
    switches.firstOrNull { it.name == "traditionalization" }?.let { return it }
    switches.firstOrNull { sw ->
        sw.name in TRADITIONAL_ON_SWITCH_NAMES ||
            sw.name in SIMPLIFIED_ON_SWITCH_NAMES ||
            sw.options.any { it in TRADITIONAL_ON_SWITCH_NAMES || it in SIMPLIFIED_ON_SWITCH_NAMES }
    }?.let { return it }
    return switches.firstOrNull { sw ->
        sw.states.any(::isTraditionalStateLabel) && sw.states.any(::isSimplifiedStateLabel)
    }
}

/** 判断外部方案的简繁开关当前是否处于「繁」状态。 */
internal fun isExternalTraditionalSwitchActive(sw: SchemaSwitchUiState): Boolean {
    val stateLabel = sw.states.getOrNull(sw.currentIndex).orEmpty()
    if (isTraditionalStateLabel(stateLabel)) return true
    if (isSimplifiedStateLabel(stateLabel)) return false
    if (sw.options.isNotEmpty()) {
        val activeOpt = sw.options.getOrNull(sw.currentIndex).orEmpty()
        if (activeOpt in TRADITIONAL_ON_SWITCH_NAMES) return true
        if (activeOpt in SIMPLIFIED_ON_SWITCH_NAMES) return false
    }
    return when {
        sw.name in TRADITIONAL_ON_SWITCH_NAMES -> sw.currentIndex > 0
        sw.name in SIMPLIFIED_ON_SWITCH_NAMES -> sw.currentIndex == 0
        else -> sw.currentIndex > 0
    }
}
