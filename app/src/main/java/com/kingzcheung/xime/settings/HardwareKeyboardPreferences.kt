package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.ui.keyboard.HardwareToolbarPosition

data class HardwareKeyboardOptions(
    val ctrlSpace: Boolean = true,
    /** 单独轻按 Shift 切换中/英（默认常开，不再单列开关）。 */
    val shiftTap: Boolean = true,
    val followCursor: Boolean = true,
    /** 实体键盘上屏后是否在候选浮窗显示中文联想词（独立于屏幕键盘联想）。默认关。 */
    val showAssociations: Boolean = false,
    /** 自动避开输入区域（默认常开，不再单列开关）。 */
    val avoidEditor: Boolean = true,
    val dockAtEdge: Boolean = true,
    val pageMinusEquals: Boolean = true,
    val pageBrackets: Boolean = true,
    val pageCommaPeriod: Boolean = true,
    /** 组词时按分号（;）选中当前页第 2 个候选；方案把分号当编码键（如微软双拼）时自动避让。默认关。 */
    val selectSecondSemicolon: Boolean = false,
    /** 组词时按单引号（'）选中当前页第 3 个候选；方案把单引号当编码键时自动避让。默认关。 */
    val selectThirdApostrophe: Boolean = false,
    /** 右 Alt 按住说话（超过防误触阈值后开麦，松开自动上屏）。默认开。 */
    val rightAltVoiceHold: Boolean = true,
    /** 浮条按钮：勾上 = 收起时隐藏；不勾 = 收起时也显示。展开时一律显示全部。 */
    val collapseKeyboard: Boolean = false,
    val collapseLanguage: Boolean = false,
    val collapseEmoji: Boolean = true,
    val collapseClipboard: Boolean = true,
    val collapseVoice: Boolean = true,
    val collapseSettings: Boolean = false,
    /** 闲置 3 秒自动半透明（浮条不再动时淡下去，触摸恢复）。 */
    val idleFade: Boolean = true,
    /** 浮条整体缩放：80%–150%，100% 为默认舒适大小（34dp）。 */
    val toolbarScale: Float = 1f,
    /** 游戏直通：游戏类应用里不显示工具条，实体按键直接交给游戏。默认关。 */
    val gamePassthrough: Boolean = false,
    /** 工具快捷键（Ctrl+. / Ctrl+回车 / Alt+V / Alt+H）。关掉后这些组合键交给应用。默认开。 */
    val toolShortcuts: Boolean = true,
    /** 锁定浮窗位置：工具条不能拖动，停在现在的位置（按钮照常能点）。默认关。 */
    val lockPosition: Boolean = false,
    /** 单独选了直通的应用包名（#265）：接着实体键盘时不显示工具条，按键直接给应用。默认空。 */
    val passthroughApps: Set<String> = emptySet(),
)

object HardwareKeyboardPreferences {
    const val PREFIX = "hardware_keyboard_"
    fun read(context: Context): HardwareKeyboardOptions {
        val p = SettingsPreferences.getPrefsPublic(context)
        return HardwareKeyboardOptions(
            ctrlSpace = p.getBoolean(PREFIX + "ctrl_space", true),
            shiftTap = true,
            followCursor = p.getBoolean(PREFIX + "follow_cursor", true),
            showAssociations = p.getBoolean(PREFIX + "show_associations", false),
            avoidEditor = true,
            dockAtEdge = p.getBoolean(PREFIX + "dock_edge", true),
            pageMinusEquals = p.getBoolean(PREFIX + "page_minus_equals", true),
            pageBrackets = p.getBoolean(PREFIX + "page_brackets", true),
            pageCommaPeriod = p.getBoolean(PREFIX + "page_comma_period", true),
            selectSecondSemicolon = p.getBoolean(PREFIX + "select_second_semicolon", false),
            selectThirdApostrophe = p.getBoolean(PREFIX + "select_third_apostrophe", false),
            rightAltVoiceHold = p.getBoolean(PREFIX + "right_alt_voice_hold", true),
            collapseKeyboard = p.getBoolean(PREFIX + "collapse_keyboard", false),
            collapseLanguage = p.getBoolean(PREFIX + "collapse_language", false),
            collapseEmoji = p.getBoolean(PREFIX + "collapse_emoji", true),
            collapseClipboard = p.getBoolean(PREFIX + "collapse_clipboard", true),
            collapseVoice = p.getBoolean(PREFIX + "collapse_voice", true),
            collapseSettings = p.getBoolean(PREFIX + "collapse_settings", false),
            idleFade = p.getBoolean(PREFIX + "idle_fade", true),
            toolbarScale = p.getFloat(PREFIX + "toolbar_scale", 1f).coerceIn(0.8f, 1.5f),
            gamePassthrough = p.getBoolean(PREFIX + "game_passthrough", false),
            toolShortcuts = p.getBoolean(PREFIX + "tool_shortcuts", true),
            lockPosition = p.getBoolean(PREFIX + "lock_position", false),
            passthroughApps = p.getStringSet(PREFIX + PASSTHROUGH_APPS, null)?.toSet().orEmpty(),
        )
    }
    private const val PASSTHROUGH_APPS = "passthrough_apps"
    private const val LAST_APP = "last_app"
    private const val RECENT_APPS = "recent_apps"
    private const val MAX_RECENT_APPS = 5
    /** 打开或关掉某个应用的直通；存一份新的集合，不改 getStringSet 返回的那份。 */
    fun setPassthroughApp(context: Context, packageName: String, enabled: Boolean) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val apps = prefs.getStringSet(PREFIX + PASSTHROUGH_APPS, null)?.toMutableSet() ?: mutableSetOf()
        if (enabled) apps += packageName else apps -= packageName
        prefs.edit().putStringSet(PREFIX + PASSTHROUGH_APPS, apps).apply()
    }
    /** 最近一次用实体键盘打字的应用；没记过时为 null。 */
    fun lastApp(context: Context): String? = SettingsPreferences.getPrefsPublic(context).getString(PREFIX + LAST_APP, null)
    /** 最近最多 5 个用过实体键盘打字的应用（按最新优先），兼容旧版仅存单个 last_app。 */
    fun recentApps(context: Context): List<String> {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val raw = prefs.getString(PREFIX + RECENT_APPS, null).orEmpty()
        val parsed = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (parsed.isNotEmpty()) return parsed.take(MAX_RECENT_APPS)
        return listOfNotNull(prefs.getString(PREFIX + LAST_APP, null)?.takeIf { it.isNotBlank() })
    }
    fun noteLastApp(context: Context, packageName: String) {
        if (packageName.isBlank()) return
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val updated = (listOf(packageName) + recentApps(context).filterNot { it == packageName }).take(MAX_RECENT_APPS)
        val serialized = updated.joinToString(",")
        if (prefs.getString(PREFIX + LAST_APP, null) != packageName ||
            prefs.getString(PREFIX + RECENT_APPS, null) != serialized) {
            prefs.edit()
                .putString(PREFIX + LAST_APP, packageName)
                .putString(PREFIX + RECENT_APPS, serialized)
                .apply()
        }
    }
    private const val TYPED_DEVICES = "typed_devices"
    /**
     * 真从它打出过字母、数字或空格的实体键盘（InputDevice.descriptor）。只有这些才算接了实体键盘，
     * 车、遥控器、鼠标接收器这类只声明了字母键的设备不算（见 hasPhysicalTextKeyboard）。
     */
    fun typedKeyboards(context: Context): Set<String> =
        SettingsPreferences.getPrefsPublic(context).getStringSet(PREFIX + TYPED_DEVICES, null)?.toSet().orEmpty()
    /** 记下一台打过字的键盘；存一份新的集合，不改 getStringSet 返回的那份。 */
    fun noteTypedKeyboard(context: Context, descriptor: String) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val devices = prefs.getStringSet(PREFIX + TYPED_DEVICES, null)?.toMutableSet() ?: mutableSetOf()
        if (devices.add(descriptor)) prefs.edit().putStringSet(PREFIX + TYPED_DEVICES, devices).apply()
    }
    fun set(context: Context, key: String, enabled: Boolean) {
        require(key in setOf("ctrl_space", "follow_cursor", "show_associations", "dock_edge",
            "page_minus_equals", "page_brackets", "page_comma_period", "select_second_semicolon", "select_third_apostrophe",
            "right_alt_voice_hold", "collapse_keyboard", "collapse_language", "collapse_emoji",
            "collapse_clipboard", "collapse_voice", "collapse_settings", "idle_fade",
            "game_passthrough", "tool_shortcuts", "lock_position"))
        SettingsPreferences.getPrefsPublic(context).edit().putBoolean(PREFIX + key, enabled).apply()
    }
    fun setFloat(context: Context, key: String, value: Float) {
        require(key in setOf("toolbar_scale"))
        SettingsPreferences.getPrefsPublic(context).edit().putFloat(PREFIX + key, value.coerceIn(0.8f, 1.5f)).apply()
    }
    /** 上次停放位置；没存过时返回 null，由调用方决定默认形态。 */
    internal fun readToolbarPosition(context: Context): HardwareToolbarPosition? {
        val p = SettingsPreferences.getPrefsPublic(context)
        val x = p.getFloat(PREFIX + "toolbar_x", Float.NaN)
        val y = p.getFloat(PREFIX + "toolbar_y", Float.NaN)
        return if (x.isFinite() && y.isFinite()) {
            HardwareToolbarPosition(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        } else null
    }
    internal fun setToolbarPosition(context: Context, position: HardwareToolbarPosition) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putFloat(PREFIX + "toolbar_x", position.xFraction.coerceIn(0f, 1f))
            .putFloat(PREFIX + "toolbar_y", position.yFraction.coerceIn(0f, 1f))
            .apply()
    }
}
