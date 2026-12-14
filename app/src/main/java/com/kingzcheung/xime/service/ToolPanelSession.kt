package com.kingzcheung.xime.service

import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.kingzcheung.xime.plugin.core.api.PluginResultItem
import com.kingzcheung.xime.plugin.core.api.TOOL_PANEL_EDITING_DISPLAY
import com.kingzcheung.xime.plugin.core.api.ToolResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job

internal const val TOOL_PANEL_GENERATE_TIMEOUT_MS = 45_000L

/**
 * 唯一标识一次面板打开（[panelEpoch]）及该面板内的某次异步请求（[requestId]）。
 * 打开新面板、切换插件或关闭面板时递增 [panelEpoch]；
 * 同一面板内发起初始化、动作、编辑回传或生成时递增 [requestId]。
 */
internal data class ToolPanelToken(
    val panelEpoch: Long,
    val requestId: Long,
)

/** 打开工具面板时捕获的原选区快照：使用文档绝对坐标 [start]..[end] 并携带预期选区原文以防等待期间前插移位。 */
internal data class ToolPanelSelectionSnapshot(
    val start: Int,
    val end: Int,
    val expectedText: String? = null,
)

/** 打开工具面板时绑定的宿主上下文，用于校验候选写回是否仍归属原宿主与原选区。 */
internal data class ToolPanelHostBinding(
    val admission: Long?,
    val inputSessionId: Long,
    val connection: InputConnection?,
    val selection: ToolPanelSelectionSnapshot?,
)

/** 工具面板候选向宿主写入的明确结果。 */
internal enum class ToolPanelCommitOutcome {
    COMMITTED,
    EDITOR_CHANGED,
    SELECTION_FAILED,
    COMMIT_REJECTED,
}

/**
 * 工具面板会话与请求隔离状态机（单真相源）：
 * - 面板代际与请求序号分离管理，切面板、关面板或发起新请求时立即取消旧任务；
 * - 所有对共享插件实例的调用均经单线程 [pluginLane] 串行并在执行前复核令牌，防止旧同步调用污染新面板插件状态；
 * - 持有打开面板时绑定的宿主身份与选区内容快照，写回前核验选区未被前插移位。
 */
internal class ToolPanelSession(
    val pluginLane: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
) {
    @Volatile
    var panelEpoch: Long = 0L
        private set
    @Volatile
    var requestId: Long = 0L
        private set
    @Volatile
    var pluginId: String = ""
        private set
    var hostBinding: ToolPanelHostBinding? = null
        private set
    private var activeJob: Job? = null

    fun open(pluginId: String, binding: ToolPanelHostBinding): ToolPanelToken {
        activeJob?.cancel()
        activeJob = null
        panelEpoch += 1L
        requestId += 1L
        this.pluginId = pluginId
        this.hostBinding = binding
        return ToolPanelToken(panelEpoch, requestId)
    }

    fun startRequest(jobFactory: (ToolPanelToken) -> Job): ToolPanelToken {
        activeJob?.cancel()
        requestId += 1L
        val token = ToolPanelToken(panelEpoch, requestId)
        activeJob = jobFactory(token)
        return token
    }

    fun attachJob(token: ToolPanelToken, job: Job) {
        if (!isCurrent(token)) {
            job.cancel()
            return
        }
        activeJob?.cancel()
        activeJob = job
    }

    fun isCurrent(token: ToolPanelToken): Boolean =
        panelEpoch == token.panelEpoch && requestId == token.requestId && pluginId.isNotEmpty()

    fun isPanelCurrent(panelEpoch: Long): Boolean =
        this.panelEpoch == panelEpoch && pluginId.isNotEmpty()

    /** 原选区恢复或内容核验失败后清除已失效选区，保留面板候选供用户确认光标位置后再次点击插入。 */
    fun clearSelectionBinding() {
        hostBinding = hostBinding?.copy(selection = null)
    }

    fun close() {
        activeJob?.cancel()
        activeJob = null
        panelEpoch += 1L
        requestId += 1L
        pluginId = ""
        hostBinding = null
    }
}

/**
 * 从宿主 ExtractedText 中规范化提取文档绝对坐标选区及预期文本：
 * 支持反向选区（selectionStart > selectionEnd）以及非零 startOffset，绝不把局部偏移当作文档绝对坐标。
 */
internal fun extractToolPanelSelection(
    startOffset: Int,
    selectionStart: Int,
    selectionEnd: Int,
    extractedText: CharSequence?,
    fallbackSelectedText: CharSequence? = null,
): ToolPanelSelectionSnapshot? {
    if (startOffset < 0 || selectionStart < 0 || selectionEnd < 0 || selectionStart == selectionEnd) return null
    val localStart = minOf(selectionStart, selectionEnd)
    val localEnd = maxOf(selectionStart, selectionEnd)
    val expected = when {
        extractedText != null && localEnd <= extractedText.length ->
            extractedText.subSequence(localStart, localEnd).toString()
        !fallbackSelectedText.isNullOrEmpty() -> fallbackSelectedText.toString()
        else -> null
    }
    return ToolPanelSelectionSnapshot(
        start = startOffset + localStart,
        end = startOffset + localEnd,
        expectedText = expected,
    )
}

/**
 * 工具面板宿主专用写入端口：
 * 校验 admission、输入会话与原连接；携带选区时必须先恢复绝对坐标选区并复核该选区原文未移位，
 * 任一步返回 false、原文不匹配或抛错均不污染宿主、不触发学词，交由调用方保留候选让用户确认。
 */
internal fun writeToolPanelItemToHost(
    binding: ToolPanelHostBinding?,
    currentConnection: InputConnection?,
    currentInputSessionId: Long,
    inputReadiness: InputReadiness,
    text: String,
): ToolPanelCommitOutcome {
    if (binding == null || currentConnection == null) return ToolPanelCommitOutcome.EDITOR_CHANGED
    val admission = binding.admission ?: return ToolPanelCommitOutcome.EDITOR_CHANGED
    if (!inputReadiness.accepts(admission) || binding.inputSessionId != currentInputSessionId) {
        return ToolPanelCommitOutcome.EDITOR_CHANGED
    }
    if (binding.connection != null && binding.connection !== currentConnection) {
        return ToolPanelCommitOutcome.EDITOR_CHANGED
    }
    val liveIc = (currentConnection as? TrackedInputConnection)?.base ?: currentConnection
    currentConnection.beginBatchEdit()
    return try {
        val selection = binding.selection
        if (selection != null) {
            val restored = runCatching {
                currentConnection.setSelection(selection.start, selection.end)
            }.getOrDefault(false)
            if (!restored) return ToolPanelCommitOutcome.SELECTION_FAILED
            val expected = selection.expectedText ?: return ToolPanelCommitOutcome.SELECTION_FAILED
            val liveSelected = runCatching { liveIc.getSelectedText(0)?.toString() }.getOrNull()
                ?: runCatching {
                    val ex = liveIc.getExtractedText(ExtractedTextRequest(), 0)
                    if (ex != null && ex.text != null && ex.selectionStart >= 0 && ex.selectionEnd >= 0) {
                        val ls = minOf(ex.selectionStart, ex.selectionEnd)
                        val le = maxOf(ex.selectionStart, ex.selectionEnd)
                        if (le > ls && le <= ex.text.length) ex.text.subSequence(ls, le).toString() else null
                    } else null
                }.getOrNull()
            // 破坏性选区替换采取 fail-closed：无法回读确认或回读内容与原选区不一致时一律拒绝替换，保留候选供用户确认。
            if (liveSelected == null || liveSelected != expected) {
                return ToolPanelCommitOutcome.SELECTION_FAILED
            }
        }
        val committed = runCatching { currentConnection.commitText(text, 1) }.getOrDefault(false)
        if (committed) ToolPanelCommitOutcome.COMMITTED else ToolPanelCommitOutcome.COMMIT_REJECTED
    } finally {
        runCatching { currentConnection.endBatchEdit() }
    }
}

/**
 * 生成请求结束后判定是否允许自动上屏：
 * 只允许当前有效令牌、面板可见、请求已正常完成（非异常中断或超时半成品）、
 * 非被动/实时/编辑展示态且本次请求自身产出非空结果时自动上屏，绝不读取共享 UI 列表兜底。
 */
internal fun resolveToolPanelAutoCommitItem(
    session: ToolPanelSession,
    token: ToolPanelToken,
    panelVisible: Boolean,
    displayMode: String?,
    producedItems: List<PluginResultItem>?,
    completed: Boolean = true,
): PluginResultItem? {
    if (!completed || !panelVisible || !session.isCurrent(token)) return null
    if (displayMode == ToolResult.PASSIVE.name ||
        displayMode == ToolResult.LIVE.name ||
        displayMode == TOOL_PANEL_EDITING_DISPLAY
    ) {
        return null
    }
    return producedItems?.firstOrNull()
}
