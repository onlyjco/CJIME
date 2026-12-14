package com.kingzcheung.xime.service

import android.view.inputmethod.InputConnection

/**
 * 语音写进哪个框（11-11 用户：翻译栏里要能语音输入）。开始说话时焦点在键盘自己的输入框（翻译栏、剪贴板搜索、
 * 新增固定）就记下那个框，这次说的话、临时结果都写进它，翻译栏照常停一下就翻译；否则写应用的输入框。
 * 说完前焦点挪走也不换框；那个框拿不到连接时宁可不写，也不落到后面应用的框里。
 */
internal class VoiceTarget<T : Any>(
    private val focusedInternal: () -> T?,
    private val connectionFor: (T) -> InputConnection?,
    private val host: () -> InputConnection?,
    private val isInternalActive: () -> Boolean = { false },
    private val isEditorAlive: (T) -> Boolean = { true },
) {
    /** 这次说话写的键盘内部输入框；写应用输入框或内部框尚未挂载时为 null。 */
    var editor: T? = null
        private set

    /** 本次会话在逻辑上属于内部框（即使 EditText 暂未挂载，也绝不回落到宿主输入框）。 */
    private var internalSession: Boolean = false

    val internal: Boolean get() = internalSession || editor != null

    /** 开始说话时调用一次：先捕获逻辑目标，再绑定实例。 */
    fun begin() {
        val box = focusedInternal()
        editor = box
        internalSession = box != null || isInternalActive()
    }

    /** 关闭内部编辑器或放弃会话时立即解绑已销毁/隐藏的编辑器引用。 */
    fun clear() {
        editor = null
        internalSession = false
    }

    /** 主动结束会话后解绑内部编辑器引用；保持 [internalSession] 锁定直到下一次 [begin]，防止迟到回调回落宿主。 */
    fun clearIf(box: T?) {
        if (box != null && editor === box) {
            editor = null
            internalSession = true
        }
    }

    fun connection(): InputConnection? = when {
        editor != null -> if (isEditorAlive(editor!!)) connectionFor(editor!!) else null
        internalSession -> null
        else -> host()
    }
}
