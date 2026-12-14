package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.settings.LayoutKind
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 布局手势开关（[ToolbarButton.LAYOUT_GESTURES]）和普通入口一样可在「排列」里隐藏、排序；
 * 只在适用的布局出现（排列页同样只列出当前键盘会出现的）；这里决定适用布局、开关状态和存储键。
 * 「滑行输入」按当前键盘管两个开关：英文 26 键是英文滑行，中文全拼、双拼 26 键（[chinese] 为真）是「中文滑行输入」，
 * 两个开关各自独立，开英文不会顺带开中文（用户 10-31）。九键（[nine] 为真）上它管「九键滑行」：
 * 以前九键菜单里没有滑行开关，开了九键滑行在键盘上关不掉（用户 11-09）。
 */
internal fun ToolbarButton.appliesTo(
    kind: LayoutKind,
    hasMultiLetterKeys: Boolean = kind == LayoutKind.MERGED,
    prefs: KeyboardInputPreferences? = null,
): Boolean = when (this) {
    ToolbarButton.GLIDE -> kind == LayoutKind.ALPHABETIC || kind == LayoutKind.T9
    ToolbarButton.T9_FLICK -> kind == LayoutKind.T9
    ToolbarButton.FOURTEEN_SWIPE -> kind == LayoutKind.MERGED && hasMultiLetterKeys
    // 拂动圆盘仅在真正开启了拂动/滑动选字的方案下生效：
    // 日语九键假名始终生效；中文九键需先开启「九键拂动选字母」；14 键/合并键需先开启「双字母滑动选择」。
    ToolbarButton.FLICK_DISC -> when (kind) {
        LayoutKind.KANA_KEYPAD -> true
        LayoutKind.T9 -> prefs?.let { ToolbarButton.T9_FLICK.gestureOn(it) } ?: true
        LayoutKind.MERGED -> hasMultiLetterKeys && (prefs?.fourteenLetterSwipe ?: true)
        else -> false
    }
    else -> true
}

internal fun ToolbarButton.gestureOn(prefs: KeyboardInputPreferences, chinese: Boolean = false, nine: Boolean = false): Boolean = when (this) {
    ToolbarButton.GLIDE -> when {
        nine -> prefs.t9GlideTyping &&
            InputGestureLocks.lockFor(prefs, InputGestureLock.Option.T9_GLIDE_TYPING, true) == null
        chinese -> prefs.chineseGlideTyping &&
            InputGestureLocks.lockFor(prefs, InputGestureLock.Option.CHINESE_GLIDE_TYPING, true) == null
        else -> prefs.glideTyping &&
            InputGestureLocks.lockFor(prefs, InputGestureLock.Option.GLIDE_TYPING, true) == null
    }
    ToolbarButton.T9_FLICK -> prefs.t9FlickLetters &&
        InputGestureLocks.lockFor(prefs, InputGestureLock.Option.T9_FLICK_LETTERS, true) == null
    ToolbarButton.FOURTEEN_SWIPE -> prefs.fourteenLetterSwipe
    ToolbarButton.FLICK_DISC -> prefs.flickDirectionDisc
    else -> false
}

/** 对应偏好键（已统一使用当前版本键，不再双写旧键）。 */
internal fun ToolbarButton.gestureKeys(chinese: Boolean = false, nine: Boolean = false): List<String> = when (this) {
    ToolbarButton.GLIDE -> if (nine) listOf("t9_glide_typing")
        else if (chinese) listOf(KeyboardInputPreferences.CHINESE_GLIDE_KEY) else listOf("glide_typing_v2")
    ToolbarButton.T9_FLICK -> listOf("t9_flick_letters")
    ToolbarButton.FOURTEEN_SWIPE -> listOf("fourteen_letter_swipe")
    ToolbarButton.FLICK_DISC -> listOf("flick_direction_disc_v2")
    else -> emptyList()
}

/** 解析菜单点击在最新配置上应产生的目标偏好或拦截锁，保证菜单与设置页遵循同一套互斥规则。 */
internal fun ToolbarButton.resolveFlipGesture(
    prefs: KeyboardInputPreferences,
    chinese: Boolean = false,
    nine: Boolean = false,
): Pair<KeyboardInputPreferences, InputGestureLock?> {
    val next = !gestureOn(prefs, chinese, nine)
    val option = when (this) {
        ToolbarButton.GLIDE -> when {
            nine -> InputGestureLock.Option.T9_GLIDE_TYPING
            chinese -> InputGestureLock.Option.CHINESE_GLIDE_TYPING
            else -> InputGestureLock.Option.GLIDE_TYPING
        }
        ToolbarButton.T9_FLICK -> InputGestureLock.Option.T9_FLICK_LETTERS
        else -> null
    }
    val lock = option?.let { InputGestureLocks.lockFor(prefs, it, next) }
    if (lock != null) return prefs to lock
    val updated = when (this) {
        ToolbarButton.GLIDE -> when {
            nine -> prefs.copy(t9GlideTyping = next)
            chinese -> prefs.copy(chineseGlideTyping = next)
            else -> prefs.copy(glideTyping = next)
        }
        ToolbarButton.T9_FLICK -> prefs.copy(t9FlickLetters = next)
        ToolbarButton.FOURTEEN_SWIPE -> prefs.copy(fourteenLetterSwipe = next)
        ToolbarButton.FLICK_DISC -> prefs.copy(flickDirectionDisc = next)
        else -> prefs
    }
    return updated to null
}

/** 在 writeLock 内基于磁盘最新偏好校验互斥锁并只写入发生变化的键，避免旧快照覆盖其他设置或绕过笔画筛选锁。 */
internal fun ToolbarButton.flipGesture(
    context: Context,
    @Suppress("UNUSED_PARAMETER") prefs: KeyboardInputPreferences,
    chinese: Boolean = false,
    nine: Boolean = false,
) {
    var blockedBy: InputGestureLock? = null
    KeyboardInputPreferences.update(context) {
        val (updated, lock) = resolveFlipGesture(this, chinese, nine)
        blockedBy = lock
        updated
    }
    blockedBy?.let { lock ->
        android.widget.Toast.makeText(context, "$label${lock.message}", android.widget.Toast.LENGTH_SHORT).show()
    }
}
