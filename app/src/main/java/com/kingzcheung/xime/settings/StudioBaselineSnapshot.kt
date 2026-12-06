package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * 视觉工坊测试安全网：
 * - 用户首次进入「键盘可视化自定义（测试）」时，自动对当前纯外观偏好打一份快照；
 * - 点击顶部「一键还原测试改动」时，清空全部视觉工坊自定义（调色板、字体、皮肤图、单键几何/皮肤）
 *   并将白名单内的纯视觉外观偏好恢复到进入前的原样，绝不误回滚键盘高度、宽按键、数字行、
 *   词库、方案部署、学习记录、智能联想、纠错、手势、按键音与剪贴板等输入习惯设置。
 */
object StudioBaselineSnapshot {
    const val PREF_KEY = "studio_test_baseline_v1"

    /** 仅还原纯视觉外观类偏好（白名单制，避免任何输入习惯或布局尺寸被误回滚）。 */
    private val MANAGED_APPEARANCE_EXACT = setOf(
        "keyboard_theme",
        "dark_mode",
        SettingsPreferences.KEY_VISUAL_STYLE,
        SettingsPreferences.KEY_KEY_SHAPE,
        SettingsPreferences.KEY_GLASS_LIQUID,
        SettingsPreferences.KEY_GLASS_LIQUID_STRENGTH,
        SettingsPreferences.KEY_GLASS_SOFT_TOP_EDGE,
        SettingsPreferences.KEY_ROUNDED_KEYBOARD_BOTTOM,
        SettingsPreferences.KEY_ROUNDED_KEYBOARD_TOP,
        SettingsPreferences.KEY_SHOW_PRESS_BUBBLE,
        KeyEffectPreferences.GLOW,
        KeyEffectPreferences.ANIMATION,
        "key_text_scale",
        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.EMOJI_SIZE_SCALE_KEY,
        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CORNER_HINT_OPACITY_KEY,
        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.HIDE_FUNCTION_KEY_HINTS_KEY,
        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.UPPERCASE_KEY_LABELS_KEY,
        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_UPPERCASE_KEY_LABELS_KEY,
    )

    private val MANAGED_APPEARANCE_PREFIXES = listOf(
        "frosted_glass_",
        "key_gap_light_",
    )

    internal fun isManagedUiPrefKey(key: String): Boolean {
        if (key == PREF_KEY || key == KeyCustomStyleStore.PREF_KEY) return false
        if (key in MANAGED_APPEARANCE_EXACT) return true
        val lower = key.lowercase()
        return MANAGED_APPEARANCE_PREFIXES.any { lower.startsWith(it) }
    }

    fun hasSnapshot(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).contains(PREF_KEY)

    /** 若尚未保存进入前基线，则立即静默快照一份；已有基线时保持最早基线不被覆盖。 */
    fun captureIfAbsent(context: Context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        if (prefs.contains(PREF_KEY)) return
        captureNow(prefs)
    }

    fun captureNow(prefs: SharedPreferences) {
        val encoded = encodePrefs(prefs.all)
        prefs.edit().putString(PREF_KEY, encoded).apply()
    }

    /**
     * 检查当前是否有任何测试期改动（包括视觉工坊隔离配置或相对基线变化的主线偏好）。
     */
    fun hasAnyTestChange(context: Context, customStyle: KeyCustomStyleConfig): Boolean {
        if (customStyle.hasAnyOverride || customStyle.enabled) return true
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val raw = prefs.getString(PREF_KEY, null) ?: return false
        return encodedDiffersFromCurrent(raw, prefs.all)
    }

    /**
     * 一键还原全部测试改动：
     * 1. 清空 `KeyCustomStyleStore`；
     * 2. 将所有被快照的界面偏好恢复到进入测试页之前的值（删除测试期新增的托管键）；
     * 3. 保留一份新的干净基线（若用户仍停留在测试页可继续反复测试并再次还原）。
     */
    fun restoreAll(context: Context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val raw = prefs.getString(PREF_KEY, null)
        val editor = prefs.edit()
        editor.remove(KeyCustomStyleStore.PREF_KEY)
        if (!raw.isNullOrBlank()) {
            applySnapshotToEditor(raw, prefs.all.keys, editor)
        }
        editor.remove(PREF_KEY)
        editor.commit()
    }

    internal fun encodePrefs(all: Map<String, *>): String {
        val root = JSONObject()
        all.forEach { (key, value) ->
            if (!isManagedUiPrefKey(key) || value == null) return@forEach
            val entry = JSONObject()
            when (value) {
                is Boolean -> {
                    entry.put("t", "b")
                    entry.put("v", value)
                }
                is Int -> {
                    entry.put("t", "i")
                    entry.put("v", value)
                }
                is Long -> {
                    entry.put("t", "l")
                    entry.put("v", value)
                }
                is Float -> {
                    entry.put("t", "f")
                    entry.put("v", value.toDouble())
                }
                is String -> {
                    entry.put("t", "s")
                    entry.put("v", value)
                }
                is Set<*> -> {
                    entry.put("t", "set")
                    val arr = JSONArray()
                    value.filterIsInstance<String>().sorted().forEach { arr.put(it) }
                    entry.put("v", arr)
                }
                else -> return@forEach
            }
            root.put(key, entry)
        }
        return root.toString()
    }

    internal fun encodedDiffersFromCurrent(snapshotJson: String, currentAll: Map<String, *>): Boolean {
        return runCatching {
            val currentJson = encodePrefs(currentAll)
            val snapObj = JSONObject(snapshotJson)
            val curObj = JSONObject(currentJson)
            if (snapObj.length() != curObj.length()) return true
            val keys = snapObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (!curObj.has(k)) return true
                if (snapObj.getJSONObject(k).toString() != curObj.getJSONObject(k).toString()) return true
            }
            false
        }.getOrDefault(false)
    }

    internal fun applySnapshotToEditor(
        snapshotJson: String,
        currentKeys: Set<String>,
        editor: SharedPreferences.Editor,
    ) {
        val root = runCatching { JSONObject(snapshotJson) }.getOrNull() ?: return
        val restoredKeys = HashSet<String>()
        val it = root.keys()
        while (it.hasNext()) {
            val key = it.next()
            if (!isManagedUiPrefKey(key)) continue
            val entry = root.optJSONObject(key) ?: continue
            restoredKeys.add(key)
            when (entry.optString("t")) {
                "b" -> editor.putBoolean(key, entry.optBoolean("v"))
                "i" -> editor.putInt(key, entry.optInt("v"))
                "l" -> editor.putLong(key, entry.optLong("v"))
                "f" -> editor.putFloat(key, entry.optDouble("v").toFloat())
                "s" -> editor.putString(key, entry.optString("v"))
                "set" -> {
                    val arr = entry.optJSONArray("v")
                    val set = LinkedHashSet<String>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) set.add(arr.optString(i))
                    }
                    editor.putStringSet(key, set)
                }
            }
        }
        // 删除测试期间新增的托管 UI 偏好键
        for (key in currentKeys) {
            if (isManagedUiPrefKey(key) && key !in restoredKeys) {
                editor.remove(key)
            }
        }
    }
}
