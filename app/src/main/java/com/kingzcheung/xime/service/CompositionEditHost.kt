package com.kingzcheung.xime.service

/**
 * Service 持有的预编辑 / 局部改词 / 笔画筛选会话桥接器。
 *
 * 所有由键盘界面挂接的编辑回调都绑定到具体的 [inputSessionId]；一旦切换输入框或开启新输入会话，
 * 旧会话的闭包立即失效（即使 Compose 尚未完成下一帧重组或 dispose，也不会把旧编辑态写进新输入框）。
 */
class CompositionEditHost(
    private val currentSessionId: () -> Long,
) {
    data class Registration(
        val sessionId: Long,
        val onPreeditKeyInput: ((String) -> Boolean)? = null,
        val onPreeditCursorMove: ((String) -> Boolean)? = null,
        val onDismissPreeditEditor: (() -> Unit)? = null,
        val onExitPreeditEditor: (() -> Unit)? = null,
        val onSentenceGlideCode: ((String) -> Boolean)? = null,
        val onSentenceHorizontalDelete: (() -> Unit)? = null,
        val onCommitFirstStrokeCandidateForSymbol: (() -> Boolean)? = null,
    )

    @Volatile private var registration: Registration? = null

    private fun active(): Registration? {
        val reg = registration ?: return null
        return if (reg.sessionId == currentSessionId()) reg else null
    }

    fun attach(reg: Registration?) {
        registration = reg?.takeIf { it.sessionId == currentSessionId() }
    }

    fun clear() {
        registration = null
    }

    fun clearIfSessionChanged(newSessionId: Long) {
        val reg = registration
        if (reg != null && reg.sessionId != newSessionId) {
            registration = null
        }
    }

    val isInterceptingKeys: Boolean get() = active()?.onPreeditKeyInput != null
    val hasActiveEditor: Boolean get() = active()?.onDismissPreeditEditor != null
    val isInSentenceEdit: Boolean get() = active()?.onSentenceGlideCode != null

    fun handleKeyInput(key: String): Boolean = active()?.onPreeditKeyInput?.invoke(key) == true
    fun handleCursorMove(key: String): Boolean = active()?.onPreeditCursorMove?.invoke(key) == true
    fun dismiss() { active()?.onDismissPreeditEditor?.invoke() }
    fun exit() {
        val reg = active() ?: return
        (reg.onExitPreeditEditor ?: reg.onDismissPreeditEditor)?.invoke()
    }
    fun handleSentenceGlide(code: String): Boolean = active()?.onSentenceGlideCode?.invoke(code) == true
    fun sentenceHorizontalDeleteHandler(): (() -> Unit)? = active()?.onSentenceHorizontalDelete
    fun commitFirstStrokeCandidateForSymbol(): Boolean =
        active()?.onCommitFirstStrokeCandidateForSymbol?.invoke() == true
}
