package com.kingzcheung.xime.service

import com.kingzcheung.xime.platform.AndroidPlatform
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.settings.EnglishSchemes
import com.kingzcheung.xime.settings.InputModes
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.LanguagePreferences
import com.kingzcheung.xime.settings.LeaveEnglishOnOpen
import com.kingzcheung.xime.settings.OrientationLayouts
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.isHandwritingSchema
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/** Keep focus callbacks responsive and serialize dictionary work with subsequent typing. */
internal class EditorInputPreparation(private val service: XimeInputMethodService) {
    fun schedule(restarting: Boolean, numberEditor: Boolean) {
        if (!RimeEngine.isInitialized() || service.uiState.value.isDeploying) return
        service.keyRouter.postRimeJob {
            val owner = InputCommandOwner.requireOwner()
            val engine = service.rimeEngine
            if (engine.isMaintaining()) return@postRimeJob
            val startedAt = android.os.SystemClock.uptimeMillis()
            val available = engine.getAvailableSchemas().toList()
            val schemasAt = android.os.SystemClock.uptimeMillis()
            val saved = SettingsPreferences.getCurrentSchema(service)
            // 横竖屏分开记布局：这个方向记的条目（横屏 26 键、竖屏九键），关着时就是 saved。
            val stored = if (service.editorInputPolicy.scoped) saved
                else OrientationLayouts.prepared(service, saved, InputModes.available(service.uiState.value.schemas))
            val selectable = selectableWithStored(stored, available, { SchemaManager.getEnabledSchemas(service) },
                ::isHandwritingSchema) { SchemaManager.isSchemaCompiled(service, it) }
            val policy = service.editorInputPolicy
            var target = policy.schemaOverride ?: LanguagePreferences.nativeSchema(stored, selectable, LanguagePreferences.enabled(service))
            if (policy.directInput && isHandwritingSchema(target)) {
                target = engine.getCurrentSchema().takeIf { it in available } ?: available.firstOrNull() ?: return@postRimeJob
            }
            var missingHandwriting = false
            if (isHandwritingSchema(target)) {
                com.kingzcheung.xime.model.ModelStorage.migrateLegacyForModel(service, "ochwpro")
                val directory = com.kingzcheung.xime.model.ModelStorage.getModelDir(service, "ochwpro")
                missingHandwriting = !java.io.File(directory, "ochwpro.onnx").isFile ||
                    !java.io.File(directory, "char_index.json").isFile
                if (missingHandwriting) target = available.firstOrNull() ?: return@postRimeJob
            }
            val handwriting = isHandwritingSchema(target)
            if (!handwriting && target !in available && !SchemaManager.isSchemaCompiled(service, target)) {
                target = available.firstOrNull() ?: return@postRimeJob
            }
            val current = engine.getCurrentSchema()
            val nativeTarget = if (handwriting) current else target
            if (nativeTarget.isEmpty()) return@postRimeJob
            val checkedAt = android.os.SystemClock.uptimeMillis()
            service.schemaController.applyPageSizeSetting(nativeTarget)
            val pageSizeAt = android.os.SystemClock.uptimeMillis()
            if (!prepareEditorEngine(current, nativeTarget, engine::switchSchema,
                    { engine.clearQueuedComposition(); engine.clearQueuedT9Composition() },
                    service.sessionController::restorePersistedSchemaOptions)) {
                FileLogger.w("InputLifecycle", "Editor preparation failed: schema unavailable")
                return@postRimeJob
            }
            val doneAt = android.os.SystemClock.uptimeMillis()
            if (doneAt - startedAt >= 100) FileLogger.w("InputLifecycle", "editor preparation ms: schemas=${schemasAt - startedAt} " +
                "checks=${checkedAt - schemasAt} pageSize=${pageSizeAt - checkedAt} engine=${doneAt - pageSizeAt} " +
                "switched=${current != nativeTarget} total=${doneAt - startedAt}")
            // #404「打开键盘时退出英文」（默认关）：进新输入框时从英文切回方案自己的语言，和按语言键切回去一样写回。
            if (!handwriting && LeaveEnglishOnOpen.applies(LeaveEnglishOnOpen.enabled(service), restarting, policy.scoped,
                    policy.engineAsciiOverride(), engine.isAsciiMode(),
                    InputLanguage.forSchema(nativeTarget) in LanguagePreferences.enabled(service))) {
                engine.setOption("ascii_mode", false)
                service.sessionController.applyPunctuationWidth(false)
                service.sessionController.persistSchemaOption("ascii_mode", false)
            }
            val ascii = engine.isAsciiMode()
            val refreshedRevision = if (restarting && current == nativeTarget && !ascii) engine.currentCandidateRevision() else 0L
            withContext(Dispatchers.Main) {
                owner.requireCurrent(service.inputReadiness, service.uiState.value.inputSessionId)
                if (refreshedRevision != 0L) {
                    service.lastClearedComposition?.let { saved ->
                        if (saved.session == service.uiState.value.inputSessionId) {
                            service.lastClearedComposition = saved.copy(revision = refreshedRevision)
                        }
                    }
                }
                if (target != saved && !policy.scoped) SettingsPreferences.setCurrentSchema(service, target)
                // 换了方向的条目时，该语言的选中条目也跟着换，语言键切回来、菜单里打勾的都是它。
                if (stored != saved && target == stored && !policy.scoped) InputModes.selectProfile(service, target,
                    InputModes.languageOf(target, service.uiState.value.schemas))
                // 字母排列（双拼、码表、英文的 QWJRTK、Colemak、自己排的布局）也换成这个方向记的那个（用户 11-20）。
                if (!policy.scoped) com.kingzcheung.xime.settings.LetterLayouts.restoreForOrientation(service)
                val refreshName = service.uiState.value.currentSchemaId != target || service.uiState.value.schemas.isEmpty() ||
                    service.schemaNameStale
                service.schemaNameStale = false
                service.uiState.value = service.uiState.value.copy(currentSchemaId = target, isAsciiMode = ascii)
                if (policy.scoped && !handwriting) {
                    service.keyboardViewModel.discardTemporaryHandwriting()
                    service.keyboardViewModel.switchMain(com.kingzcheung.xime.keyboard.MainType.FULL)
                }
                service.keyboardViewModel.applyPreparedEditorKeyboard(ascii, target, handwriting,
                    restarting && !policy.scoped, policy.field.numberPanel ||
                        numberEditor && SettingsPreferences.isAutoNumberKeyboardEnabled(service))
                service.keyboardViewModel.synchronizeInputSession(service.uiState.value.inputSessionId,
                    service.uiState.value.t9ResetSignal, ascii, target)
                policy.completePreparation(ascii, target)
                // 趁键盘刚弹出预热光标前文字缓存：API 30+ 优先零 IPC 直读 EditorInfo 预填，低版本或未预填则异步预热避免阻塞主线程。
                if (!ascii && !service.isSecretEditor() && !service.uiState.value.inputTarget.isInternal && !TerminalEditor.active) {
                    scheduleBeforeCursorWarmup(service, service.uiState.value.inputSessionId)
                }
                if (refreshName) service.sessionController.updateSchemaName()
                else service.sessionController.refreshSchemaSwitches()
                if (missingHandwriting) android.widget.Toast.makeText(service, "请先下载手写模型", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * #404 键盘弹出时从英文回到进英文之前的语言，和按语言键切回去走同一条路（ascii 英文、英文单词方案都管）。
     * 进框那一次已经切过就什么也不做；排在 [schedule] 之后，同一个引擎队列里先后执行。
     */
    fun leaveEnglishOnShow(restarting: Boolean) {
        if (!RimeEngine.isInitialized() || service.uiState.value.isDeploying) return
        if (!LeaveEnglishOnOpen.enabled(service) || restarting) return
        service.keyRouter.postRimeJob(kind = "leave-english") {
            val engine = service.rimeEngine
            if (engine.isMaintaining()) return@postRimeJob
            val policy = service.editorInputPolicy
            val english = engine.isAsciiMode() ||
                EnglishSchemes.isEnglishSchema(engine.getCurrentSchema(), service.uiState.value.schemas)
            if (!LeaveEnglishOnOpen.appliesOnShow(true, restarting, policy.scoped, policy.engineAsciiOverride(), english)) return@postRimeJob
            if (!service.schemaController.switchInputMethod())
                FileLogger.w("InputLifecycle", "leave English on show: switch refused")
        }
    }
}

/** onStartInput 时算好的两个参数，键盘真弹出来（onStartInputView）时交给 [EditorInputPreparation.schedule]。 */
internal data class PendingEditorPreparation(val restarting: Boolean, val numberEditor: Boolean)

private data class WarmupTask(
    val tracked: TrackedInputConnection,
    val future: Future<*>,
)

private val editorWarmupExecutor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "editor-warmup").apply { isDaemon = true }
}

@Volatile private var activeWarmup: WarmupTask? = null

private fun scheduleBeforeCursorWarmup(
    service: XimeInputMethodService,
    sessionId: Long,
) {
    val tracked = service.currentTrackedConnection() ?: return
    if (tracked.memory.textBefore(EditorTextMemory.CAPACITY) != null) return
    val epoch = tracked.memory.currentEditEpoch()
    if (AndroidPlatform.initialSurroundingText) {
        val initial = runCatching {
            service.currentInputEditorInfo?.getInitialTextBeforeCursor(EditorTextMemory.CAPACITY, 0)
        }.getOrNull()
        if (initial != null) {
            tracked.memory.learnIfEpoch(initial, EditorTextMemory.CAPACITY, epoch)
            return
        }
    }
    val existing = activeWarmup
    if (existing != null && existing.tracked === tracked && !existing.future.isDone) return
    val ticket = service.inputReadiness.ticket() ?: return
    val future = editorWarmupExecutor.submit {
        runCatching {
            if (service.inputReadiness.ticket() != ticket) return@submit
            if (service.uiState.value.inputSessionId != sessionId) return@submit
            if (service.currentTrackedConnection() !== tracked) return@submit
            if (tracked.memory.currentEditEpoch() != epoch) return@submit
            val read = tracked.base.getTextBeforeCursor(EditorTextMemory.CAPACITY, 0)
            if (service.inputReadiness.ticket() != ticket) return@submit
            if (service.uiState.value.inputSessionId != sessionId) return@submit
            if (service.currentTrackedConnection() !== tracked) return@submit
            tracked.memory.learnIfEpoch(read, EditorTextMemory.CAPACITY, epoch)
        }
    }
    activeWarmup = WarmupTask(tracked, future)
}

/** 首键读取光标前文字：先查内存副本；若异步预热仍在途中最多等 35 ms，超时自动熔断返回 null 避免卡住输入队列。 */
internal fun readLeftContextForFirstKey(
    service: XimeInputMethodService,
    length: Int,
    timeoutMs: Long = 35L,
): String? {
    val tracked = service.currentTrackedConnection()
    if (tracked != null) {
        tracked.memory.textBefore(length)?.let { return it }
        val warmup = activeWarmup
        if (warmup != null && warmup.tracked === tracked && !warmup.future.isDone) {
            runCatching { warmup.future.get(timeoutMs, TimeUnit.MILLISECONDS) }
            return tracked.memory.textBefore(length)
        }
    }
    return runCatching { service.currentInputConnection?.getTextBeforeCursor(length, 0)?.toString() }.getOrNull()
}
