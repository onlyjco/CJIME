package com.kingzcheung.xime.service

import android.view.inputmethod.InputConnection
import androidx.compose.runtime.mutableStateOf
import com.kingzcheung.xime.plugin.core.api.PluginResultItem
import com.kingzcheung.xime.plugin.core.api.TOOL_PANEL_EDITING_DISPLAY
import com.kingzcheung.xime.plugin.core.api.ToolResult
import com.kingzcheung.xime.rime.InputCommandQueue
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.*

/**
 * 工具面板会话隔离、宿主写回确认与切面板队列清理测试（覆盖 F08 + P0-06 / P0-07 / P0-08）。
 */
class ToolPanelEditorChangeTest {
    private data class Harness(
        val service: XimeInputMethodService,
        val connection: InputConnection,
        val session: ToolPanelSession,
        val prediction: PredictionManager,
        val uiState: androidx.compose.runtime.MutableState<InputUIState>,
    )

    private fun service(
        readiness: InputReadiness,
        admission: Long?,
        selection: ToolPanelSelectionSnapshot? = ToolPanelSelectionSnapshot(0, 4, null),
        inputSessionId: Long = 1L,
        isChinese: Boolean = true,
    ): Harness {
        val service = mock<XimeInputMethodService>()
        val connection = mock<InputConnection>()
        val session = ToolPanelSession()
        val prediction = mock<PredictionManager>()
        val uiState = mutableStateOf(InputUIState(toolPanelVisible = true, inputSessionId = inputSessionId))
        if (admission != null) {
            session.open(
                pluginId = "test-plugin",
                binding = ToolPanelHostBinding(
                    admission = admission,
                    inputSessionId = inputSessionId,
                    connection = connection,
                    selection = selection,
                ),
            )
        }
        mapOf(
            "uiState" to uiState,
            "inputReadiness" to readiness,
            "toolPanelSession" to session,
            "predictionManager" to prediction,
        ).forEach { (name, value) ->
            XimeInputMethodService::class.java.getDeclaredField(name).apply {
                isAccessible = true
                set(service, value)
            }
        }
        whenever(service.uiState).thenReturn(uiState)
        whenever(service.toolPanelSession).thenReturn(session)
        whenever(service.predictionManager).thenReturn(prediction)
        whenever(service.isChineseMode).thenReturn(isChinese)
        whenever(service.currentInputConnection).thenReturn(connection)
        doCallRealMethod().whenever(service).commitToolPanelItem(any<String>(), any<String>())
        doCallRealMethod().whenever(service).commitToolPanelItem(any<PluginResultItem>())
        return Harness(service, connection, session, prediction, uiState)
    }

    @Test fun resultFromThePreviousEditorIsDropped() {
        val readiness = InputReadiness().apply { completeStartup() }
        val opened = readiness.ticket()
        readiness.newEditorSession() // restartInput：同一个连接对象，新的正文
        val h = service(readiness, opened)

        val outcome = h.service.commitToolPanelItem("旧输入框的生成结果", "item-1")

        assertEquals(ToolPanelCommitOutcome.EDITOR_CHANGED, outcome)
        verify(h.connection, never()).setSelection(any(), any())
        verify(h.connection, never()).commitText(any(), any())
        verify(h.prediction, never()).appendCommittedText(any())
        verify(h.service).closeToolPanel()
    }

    @Test fun panelClosedWithoutAnEditorIdentityCommitsNothing() {
        val readiness = InputReadiness().apply { completeStartup() }
        val h = service(readiness, null)

        val outcome = h.service.commitToolPanelItem("结果", "item-1")

        assertEquals(ToolPanelCommitOutcome.EDITOR_CHANGED, outcome)
        verify(h.connection, never()).commitText(any(), any())
    }

    @Test fun `P0-06 切换插件面板后旧请求被取消且绝不能跨面板自动提交`() {
        val session = ToolPanelSession()
        val binding = ToolPanelHostBinding(admission = 1L, inputSessionId = 1L, connection = null, selection = null)
        val tokenA = session.open("plugin-A", binding)
        val jobA = Job()
        session.attachJob(tokenA, jobA)

        // 直接切到插件 B：旧任务被立即取消，旧令牌失效
        val tokenB = session.open("plugin-B", binding)
        assertTrue(jobA.isCancelled)
        assertFalse(session.isCurrent(tokenA))
        assertTrue(session.isCurrent(tokenB))

        val itemB = PluginResultItem(id = "b1", text = "B 的结果")
        // 旧 A 请求完成时即使面板仍可见，也绝不能触发自动上屏
        assertNull(
            resolveToolPanelAutoCommitItem(
                session = session,
                token = tokenA,
                panelVisible = true,
                displayMode = ToolResult.DIRECT.name,
                producedItems = listOf(PluginResultItem(id = "a1", text = "A 的结果")),
            )
        )
        // 空结果不触发自动上屏（绝不读共享列表兜底）
        assertNull(
            resolveToolPanelAutoCommitItem(
                session = session,
                token = tokenB,
                panelVisible = true,
                displayMode = ToolResult.DIRECT.name,
                producedItems = emptyList(),
            )
        )
        // PASSIVE / LIVE / EDITING 不自动上屏
        assertNull(resolveToolPanelAutoCommitItem(session, tokenB, true, ToolResult.PASSIVE.name, listOf(itemB)))
        assertNull(resolveToolPanelAutoCommitItem(session, tokenB, true, ToolResult.LIVE.name, listOf(itemB)))
        assertNull(resolveToolPanelAutoCommitItem(session, tokenB, true, TOOL_PANEL_EDITING_DISPLAY, listOf(itemB)))
        // 仅当前 B 请求自身非空结果在 DIRECT 模式下允许自动上屏
        assertEquals(itemB, resolveToolPanelAutoCommitItem(session, tokenB, true, ToolResult.DIRECT.name, listOf(itemB)))
    }

    @Test fun `P0-06 同面板发起新请求立即取消旧请求并使旧令牌失效`() {
        val session = ToolPanelSession()
        val binding = ToolPanelHostBinding(admission = 1L, inputSessionId = 1L, connection = null, selection = null)
        val openToken = session.open("plugin-A", binding)
        val initJob = Job()
        session.attachJob(openToken, initJob)

        val actionJob = Job()
        val actionToken = session.startRequest { actionJob }
        assertTrue(initJob.isCancelled)
        assertFalse(session.isCurrent(openToken))
        assertTrue(session.isCurrent(actionToken))

        val generateJob = Job()
        val generateToken = session.startRequest { generateJob }
        assertTrue(actionJob.isCancelled)
        assertFalse(session.isCurrent(actionToken))
        assertTrue(session.isCurrent(generateToken))

        session.close()
        assertTrue(generateJob.isCancelled)
        assertFalse(session.isCurrent(generateToken))
    }

    @Test fun `P0-07 选区恢复失败时不写入不学词不关窗并清理过期选区`() {
        val readiness = InputReadiness().apply { completeStartup() }
        val opened = readiness.ticket()
        val h = service(readiness, opened, selection = ToolPanelSelectionSnapshot(2, 6, "原选区"))
        whenever(h.connection.setSelection(2, 6)).thenReturn(false)

        val outcome = h.service.commitToolPanelItem(PluginResultItem(id = "id-2", text = "改写结果"))

        assertEquals(ToolPanelCommitOutcome.SELECTION_FAILED, outcome)
        verify(h.connection).setSelection(2, 6)
        verify(h.connection, never()).commitText(any(), any())
        verify(h.prediction, never()).appendCommittedText(any())
        verify(h.prediction, never()).recordInput(any())
        verify(h.service, never()).closeToolPanel()
        assertNull(h.session.hostBinding?.selection)
    }

    @Test fun `P0-07 宿主拒绝 commitText 时保留面板且不学词`() {
        val readiness = InputReadiness().apply { completeStartup() }
        val opened = readiness.ticket()
        val h = service(readiness, opened, selection = ToolPanelSelectionSnapshot(0, 3, "原文"))
        whenever(h.connection.setSelection(0, 3)).thenReturn(true)
        whenever(h.connection.getSelectedText(0)).thenReturn("原文")
        whenever(h.connection.commitText("改写结果", 1)).thenReturn(false)

        val outcome = h.service.commitToolPanelItem(PluginResultItem(id = "id-2", text = "改写结果"))

        assertEquals(ToolPanelCommitOutcome.COMMIT_REJECTED, outcome)
        verify(h.prediction, never()).appendCommittedText(any())
        verify(h.prediction, never()).recordInput(any())
        verify(h.service, never()).closeToolPanel()
    }

    @Test fun `P0-07 宿主接受写入时才记录中文联想并关闭面板`() {
        val readiness = InputReadiness().apply { completeStartup() }
        val opened = readiness.ticket()
        val h = service(readiness, opened, selection = ToolPanelSelectionSnapshot(0, 3, "原文"))
        whenever(h.connection.setSelection(0, 3)).thenReturn(true)
        whenever(h.connection.getSelectedText(0)).thenReturn("原文")
        whenever(h.connection.commitText("改写结果", 1)).thenReturn(true)
        // 无 pluginId 以避免触发未初始化的 serviceScope
        h.session.open(
            pluginId = "",
            binding = ToolPanelHostBinding(
                admission = opened,
                inputSessionId = 1L,
                connection = h.connection,
                selection = ToolPanelSelectionSnapshot(0, 3, "原文"),
            ),
        )

        val outcome = h.service.commitToolPanelItem(PluginResultItem(id = "id-dup-2", text = "改写结果"))

        assertEquals(ToolPanelCommitOutcome.COMMITTED, outcome)
        verify(h.prediction).appendCommittedText("改写结果")
        verify(h.prediction).recordInput("改写结果")
        verify(h.service).closeToolPanel()
    }

    @Test fun `B6 反向选区与非零 startOffset 规范化为绝对坐标且选区被前插移位时拒绝替换`() {
        val snap = extractToolPanelSelection(
            startOffset = 100,
            selectionStart = 5,
            selectionEnd = 2,
            extractedText = "01目标文字67",
        )
        assertEquals(ToolPanelSelectionSnapshot(102, 105, "目标文"), snap)

        val readiness = InputReadiness().apply { completeStartup() }
        val opened = readiness.ticket()
        val h = service(readiness, opened, selection = snap)
        whenever(h.connection.setSelection(102, 105)).thenReturn(true)
        // 等待期间宿主在前部插入了文字，原坐标现在对应的是另一段文本
        whenever(h.connection.getSelectedText(0)).thenReturn("前插字")

        val outcome = h.service.commitToolPanelItem(PluginResultItem(id = "id-b6", text = "改写"))

        assertEquals(ToolPanelCommitOutcome.SELECTION_FAILED, outcome)
        verify(h.connection, never()).commitText(any(), any())
        verify(h.service, never()).closeToolPanel()
        assertNull(h.session.hostBinding?.selection)
    }

    @Test fun `B6 恢复选区后无法回读正文或缺少预期原文时 fail-closed 拒绝破坏性替换`() {
        val readiness = InputReadiness().apply { completeStartup() }
        val opened = readiness.ticket()
        val h = service(readiness, opened, selection = ToolPanelSelectionSnapshot(1, 2, "乙"))
        whenever(h.connection.setSelection(1, 2)).thenReturn(true)
        whenever(h.connection.getSelectedText(0)).thenReturn(null)
        whenever(h.connection.getExtractedText(any(), any())).thenReturn(null)

        val outcome = h.service.commitToolPanelItem(PluginResultItem(id = "id-b6-unreadable", text = "改写"))

        assertEquals(ToolPanelCommitOutcome.SELECTION_FAILED, outcome)
        verify(h.connection, never()).commitText(any(), any())
        verify(h.service, never()).closeToolPanel()
    }

    @Test fun `B7 生成异常中断或未完成半成品绝不自动上屏`() {
        val session = ToolPanelSession()
        val token = session.open(
            "plugin-direct",
            ToolPanelHostBinding(admission = 1L, inputSessionId = 1L, connection = null, selection = null),
        )
        val partial = listOf(PluginResultItem(id = "p1", text = "半成品"))
        assertNull(
            resolveToolPanelAutoCommitItem(
                session = session,
                token = token,
                panelVisible = true,
                displayMode = ToolResult.DIRECT.name,
                producedItems = partial,
                completed = false,
            )
        )
        assertEquals(
            partial[0],
            resolveToolPanelAutoCommitItem(
                session = session,
                token = token,
                panelVisible = true,
                displayMode = ToolResult.DIRECT.name,
                producedItems = partial,
                completed = true,
            )
        )
    }

    @Test fun `B10 复用 EditText 切换插件面板后旧插件的 EditorTargetSnapshot 立即失效`() {
        val snapshotA = EditorTargetSnapshot(
            sessionId = 1L,
            target = InputTarget.ToolPanel,
            targetGeneration = 3L,
            editText = null,
            toolPanelEpoch = 1L,
        )
        val stateA = InputUIState(
            inputSessionId = 1L,
            toolPanelVisible = true,
            toolPanelInputFocused = true,
            toolPanelRequestEpoch = 1L,
        )
        val stateB = stateA.copy(toolPanelRequestEpoch = 2L)
        assertTrue(snapshotA.matches(stateA, 3L))
        assertFalse(snapshotA.matches(stateB, 3L))
    }

    @Test fun `P0-08 打开面板前即便候选尚未显示只要输入队列有待执行命令也必须走队列清理`() {
        val svc = mock<XimeInputMethodService>()
        val queue = mock<InputCommandQueue>()
        val router = mock<ImeKeyRouter>()
        whenever(queue.hasPendingCommands).thenReturn(true)
        mapOf(
            "candidateState" to mutableStateOf(CandidateState()),
            "inputCommands" to queue,
            "keyRouter" to router,
            "inlineComposition" to InlineCompositionTracker(),
            "t9PartialSegments" to mutableListOf<String>(),
        ).forEach { (name, value) ->
            XimeInputMethodService::class.java.getDeclaredField(name).apply {
                isAccessible = true
                set(svc, value)
            }
        }
        whenever(svc.candidateState).thenReturn(mutableStateOf(CandidateState()))
        whenever(svc.inputCommands).thenReturn(queue)
        whenever(svc.keyRouter).thenReturn(router)
        whenever(svc.inlineComposition).thenReturn(InlineCompositionTracker())
        whenever(svc.t9PartialSegments).thenReturn(mutableListOf())
        doCallRealMethod().whenever(svc).clearCompositionForPanelSwitch()

        svc.clearCompositionForPanelSwitch()

        verify(router).dropCompositionForTargetChange()
    }
}
