package com.kingzcheung.xime.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ShiftMode {
    OFF, SINGLE, CAPS, HELD;

    val isShifted: Boolean get() = this != OFF

    /** 快速连按时键面可能尚未重组，提交字母以当前状态为准；动作名不参与转换。 */
    fun applyToKey(key: String): String =
        if (key.length == 1 && (key[0] in 'a'..'z' || key[0] in 'A'..'Z')) {
            if (isShifted) key.uppercase() else key.lowercase()
        } else key
}

/** 图标、键帽与输入共用一个状态，避免大小写开关和锁定状态脱节。 */
internal class KeyboardShiftState {
    private val _mode = MutableStateFlow(ShiftMode.OFF)
    val mode = _mode.asStateFlow()

    private var beforeHold = ShiftMode.OFF
    private var usedWhileHeld = false
    /** 当前 SINGLE 是否由英文句首自动大写自动点亮（非用户手动按 Shift）。 */
    private var autoApplied = false
    /** 最近一次按键消费的 Shift 是否来自自动大写（用于记词时识别首字母为自动大写）。 */
    @Volatile
    private var lastTypedAuto = false

    fun beginHold() {
        if (_mode.value == ShiftMode.HELD) return
        beforeHold = _mode.value
        usedWhileHeld = false
        _mode.value = ShiftMode.HELD
    }

    /** Returns whether another key used the held modifier; the button then suppresses its tap. */
    fun endHold(): Boolean {
        val used = usedWhileHeld
        if (_mode.value == ShiftMode.HELD) {
            if (used && beforeHold == ShiftMode.SINGLE) {
                autoApplied = false
                _mode.value = ShiftMode.OFF
            } else {
                _mode.value = beforeHold
            }
        }
        usedWhileHeld = false
        return used
    }

    /** 返回 true 表示用户手动点掉了句首自动大写点亮的 Shift。 */
    fun singleTap(): Boolean {
        val dismissedAuto = _mode.value == ShiftMode.SINGLE && autoApplied
        autoApplied = false
        _mode.value = if (_mode.value == ShiftMode.OFF) ShiftMode.SINGLE else ShiftMode.OFF
        return dismissedAuto
    }

    fun doubleTap() {
        autoApplied = false
        _mode.value = if (_mode.value == ShiftMode.CAPS) ShiftMode.OFF else ShiftMode.CAPS
    }

    fun setShifted(shifted: Boolean) {
        if (!shifted) reset()
        else if (_mode.value == ShiftMode.OFF) {
            autoApplied = false
            _mode.value = ShiftMode.SINGLE
        }
    }

    /**
     * 句首自动大写视觉同步（方案 A）：
     * - [shouldShift] 为 true 且当前为 OFF 时，自动点亮 SINGLE；
     * - [shouldShift] 为 false 时，仅撤回自动点亮的 SINGLE，绝不干扰用户手动按下的 SINGLE / CAPS / HELD。
     */
    fun applyAutoShift(shouldShift: Boolean) {
        if (shouldShift) {
            if (_mode.value == ShiftMode.OFF) {
                autoApplied = true
                lastTypedAuto = false
                _mode.value = ShiftMode.SINGLE
            }
        } else if (_mode.value == ShiftMode.SINGLE && autoApplied) {
            autoApplied = false
            lastTypedAuto = false
            _mode.value = ShiftMode.OFF
        }
    }

    fun onCharacterTyped() {
        if (_mode.value == ShiftMode.HELD) {
            usedWhileHeld = true
            lastTypedAuto = false
        } else if (_mode.value == ShiftMode.SINGLE) {
            lastTypedAuto = autoApplied
            reset()
        } else {
            lastTypedAuto = false
        }
    }

    fun consumeAutoShiftTyped(): Boolean {
        val value = lastTypedAuto
        lastTypedAuto = false
        return value
    }

    /**
     * 清掉单次大写和大写锁定。手指还按着 Shift 时保持按住（引擎部署完、换输入框、切中英都会重置键盘，
     * 不能替用户松开 Shift，用户 10-25：CyLM 的 M 变小写），松手后回到小写。
     */
    fun reset() {
        beforeHold = ShiftMode.OFF
        if (_mode.value == ShiftMode.HELD) return
        usedWhileHeld = false
        autoApplied = false
        _mode.value = ShiftMode.OFF
    }
}
