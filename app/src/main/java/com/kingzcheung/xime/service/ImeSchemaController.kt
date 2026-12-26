package com.kingzcheung.xime.service

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import android.widget.Toast
import com.kingzcheung.xime.MainActivity
import com.kingzcheung.xime.ui.keyboard.JapaneseKanaAction
import com.kingzcheung.xime.ui.keyboard.isHandwritingSchema
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import com.kingzcheung.xime.ui.keyboard.japaneseKanaRomaji
import com.kingzcheung.xime.rime.RimeProcessResult
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SchemaConfigHelper
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputMode
import com.kingzcheung.xime.settings.InputModes
import com.kingzcheung.xime.settings.InputProfileSelection
import com.kingzcheung.xime.settings.LanguagePreferences
import com.kingzcheung.xime.settings.LanguageSwitchPreferences
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.util.FileLogger
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 缺手写模型时打开的下载页（HandwritingEngine.hasModel 认的是 ochwpro）。 */
internal const val HANDWRITING_MODEL_DOWNLOAD_ROUTE = "model_market_detail/ochwpro"

/** Reuse the settings activity; onNewIntent handles explicit destinations without recreating it. */
internal fun settingsActivityIntent(context: android.content.Context, route: String? = null) =
    Intent(context, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        route?.let { putExtra("open_fragment", it) }
    }

/**
 * 方案管理与输入模式切换。
 *
 * 承载方案切换（switchSchema/applyPageSizeSetting）、部署（reloadConfig/deploy/deploySchema/downloadSchema）、
 * 中英切换（switchInputMethod）、工具栏编辑动作、键盘高度与浮动模式调整。
 * 共享状态通过 service 引用访问。
 */
internal class ImeSchemaController(private val service: XimeInputMethodService) {
    private data class RadicalInputSegment(
        val code: String,
        val fromGlide: Boolean,
    )

    private data class RadicalLookupSession(
        val prevSchemaId: String,
        val prevSchemaName: String,
        val prevAsciiMode: Boolean,
        val prevHandwriting: Boolean,
        val activeScheme: com.kingzcheung.xime.settings.DoublePinyinScheme?,
        val displaySchemaId: String,
        var input: String = "",
        val segments: MutableList<RadicalInputSegment> = ArrayList(),
        var queryGeneration: Long = 0L,
    )

    @Volatile private var radicalLookupSession: RadicalLookupSession? = null

    private fun clearRadicalLookupState() {
        radicalLookupSession = null
        service.sessionController.resetGlideTracking()
        if (service.uiState.value.isRadicalLookupMode) {
            service.endComposingInputBox()
            service.uiState.value = service.uiState.value.copy(isRadicalLookupMode = false)
        }
    }

    private fun currentLanguage(): InputLanguage = if (service.rimeEngine.isAsciiMode()) InputLanguage.ENGLISH
        else InputModes.languageOf(service.rimeEngine.getCurrentSchema(), service.uiState.value.schemas)

    /** 手写面板（临时手写或手写方案页）此刻是否开着。 */
    private fun handwritingOpen(): Boolean = service.keyboardViewModel.let {
        it.hasTemporaryHandwriting || it.page.value == com.kingzcheung.xime.keyboard.KeyboardPage.Main(com.kingzcheung.xime.keyboard.MainType.HANDWRITING)
    }

    /** 手写打开时切换了语言：新语言也能手写就重新打开手写（换成新语言的识别），否则留在该语言的键盘。 */
    private fun reopenHandwriting(wasOpen: Boolean, language: InputLanguage) {
        if (wasOpen && com.kingzcheung.xime.handwriting.HandwritingLanguages.keepsHandwritingOnSwitch(language,
                com.kingzcheung.xime.handwriting.HandwritingEngine.hasModel(service, InputLanguage.CHINESE)))
            service.keyboardViewModel.enterTemporaryHandwriting()
    }

    /** 进英文之前的语言：在英文单词方案上按语言键回到这里（[com.kingzcheung.xime.settings.EnglishSchemes.nativeLanguage]）。 */
    private var nativeBeforeEnglish: InputLanguage? = null

    /** [englishProfile]：这一次切到英文用的方案（菜单点了「直接输入」），null 按「语言与方案」里选的。 */
    internal suspend fun switchInputMethod(targetLanguage: InputLanguage? = null,
        useLanguageKeyPreference: Boolean = false,
        languageSwitchMode: com.kingzcheung.xime.settings.LanguageSwitchMode? = null,
        englishProfile: String? = null): Boolean {
        if (service.editorInputPolicy.locksNativeInput) return false
        if (service.uiState.value.isRadicalLookupMode || radicalLookupSession != null) {
            withContext(Dispatchers.Main) { clearRadicalLookupState() }
        }
        val fromLanguage = currentLanguage()
        val currentSchema = service.rimeEngine.getCurrentSchema()
        val schemaLanguage = InputModes.languageOf(currentSchema, service.uiState.value.schemas)
        val entries = InputModes.available(service.uiState.value.schemas)
        val enabled = LanguagePreferences.enabled(service)
        val keyboardLanguages = entries.filter { it.profile.mode == InputMode.KEYBOARD }.map { it.profile.language }
            .filter { it in enabled }.toSet()
        // 英文单词方案本身就是英文：母语取进英文之前的语言，语言键才回得去。
        val nativeLanguage = com.kingzcheung.xime.settings.EnglishSchemes.nativeLanguage(schemaLanguage,
            nativeBeforeEnglish, InputModes.languageOrder(service), keyboardLanguages)
        val available = (keyboardLanguages + listOfNotNull(nativeLanguage.takeIf { currentSchema.isNotBlank() && it in enabled })).toSet()
        // Schema-options retain explicit ASCII behavior. The language key reads its preference;
        // physical shortcuts may override this one request without changing that preference.
        val target = targetLanguage ?: if (useLanguageKeyPreference)
            LanguageSwitchPreferences.target(fromLanguage, nativeLanguage, LanguageSwitchPreferences.forRequest(
                LanguageSwitchPreferences.read(service), languageSwitchMode),
                InputModes.languageOrder(service), available)
        else if (service.rimeEngine.isAsciiMode() || schemaLanguage == InputLanguage.ENGLISH) nativeLanguage else InputLanguage.ENGLISH
        if (target == null || target !in available) return false
        val localChoice = service.editorInputPolicy.schemaOverride?.takeIf { id ->
            entries.any { it.schemaId == id && it.profile.language == target }
        }
        // 英文：选了单词方案就换到它；直接输入在母语方案上开 ascii（在单词方案上先回母语方案）。
        val englishTarget = if (target != InputLanguage.ENGLISH) null else {
            val nativeSchema = InputProfileSelection.preferred(entries, nativeLanguage,
                InputModes.selectedProfiles(service)[nativeLanguage] ?: InputModes.rememberedModes(service, entries)[nativeLanguage])?.schemaId
            com.kingzcheung.xime.settings.EnglishSchemes.target(entries,
                englishProfile ?: localChoice ?: InputModes.selectedProfiles(service)[InputLanguage.ENGLISH],
                currentSchema, nativeSchema) ?: return false
        }
        val targetSchema = englishTarget?.schemaId ?: run {
            val selected = localChoice ?: InputModes.selectedProfiles(service)[target]
                ?: InputModes.rememberedModes(service, entries)[target]
            InputProfileSelection.preferred(entries, target, selected, currentSchema)?.schemaId
                ?: currentSchema.takeIf { schemaLanguage == target }
                ?: return false
        }
        val changesSchema = targetSchema != currentSchema
        if (changesSchema && service.keyRouter.hasPendingCandidateCommit) return false
        val candState = service.candidateState.value
        val pendingEnglish = candState.pendingEnglishText
        FileLogger.i(XimeInputMethodService.TAG, "switchInputMethod: start, pendingEnglish='${if (pendingEnglish.isEmpty()) '-' else pendingEnglish}', isComposing=${candState.isComposing}, candidates=${candState.candidates.size}")
        if (pendingEnglish.isNotEmpty()) {
            // 英文直接上屏模式：编码字符已逐字落盘，切模式只需结束本轮输入（清状态），
            // 不可再 commitText 否则会重复输出整个词。
            withContext(Dispatchers.Main) {
                service.keyRouter.clearEnglishNextWords()
                service.candidateState.value = service.candidateState.value.copy(
                    pendingEnglishText = "",
                    associationCandidates = emptyList(),
                    englishFirstCompletionPending = false,
                    englishCompletionUpdating = false,
                    englishNextWordsPending = false,
                    englishAutoCorrectionWord = null,
                    englishCorrectionWords = emptySet(),
                    englishPins = emptyList(),
                )
            }
        } else if (candState.isComposing || service.rimeEngine.getInput().isNotEmpty() ||
            service.t9PartialSegments.isNotEmpty()) {
            // 打拼音时切语言：字母原样上屏，不上屏首选（Gboard 规则，用户 2026-10-24）。
            if (!service.textCommit.commitCompositionAndLiteral(asTyped = true)) return false
        }
        if (changesSchema) {
            // Selecting a first T9/native candidate may only consume a prefix. Preserve the
            // complete remaining preview before replacing its engine, using the normal checked
            // commit path; a rejected editor commit must leave the original language intact.
            if (service.keyRouter.hasPendingCandidateCommit) return false
            val partial = service.t9PartialSegments.joinToString("") { it.text }
            val remainder = service.rimeEngine.conversionPreview().ifEmpty { service.rimeEngine.getInput() }
            if (partial.isNotEmpty() || remainder.isNotEmpty()) {
                service.keyRouter.commitSelectedText(partial + remainder)
                if (service.keyRouter.hasPendingCandidateCommit) return false
            }
        }
        // All engine changes remain in the key-processing FIFO, including native-language pairs.
        if (fromLanguage != InputLanguage.ENGLISH && !service.editorInputPolicy.scoped) {
            InputModes.rememberMode(service, currentSchema, nativeLanguage)
        }
        if (fromLanguage != InputLanguage.ENGLISH && target == InputLanguage.ENGLISH) nativeBeforeEnglish = fromLanguage
        if (changesSchema) {
            applyPageSizeSetting(targetSchema)
            if (!service.rimeEngine.switchSchema(targetSchema)) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(service, "所选方案尚未就绪，请检查输入资源", Toast.LENGTH_SHORT).show()
                }
                return false
            }
        }
        val targetAscii = englishTarget?.asciiMode == true
        if (service.rimeEngine.isAsciiMode() != targetAscii && !service.rimeEngine.toggleAsciiMode()) {
            FileLogger.e(XimeInputMethodService.TAG, "switchInputMethod: engine unavailable")
            withContext(Dispatchers.Main) { Toast.makeText(service, "输入法引擎不可用，请稍后再试", Toast.LENGTH_SHORT).show() }
            return false
        }
        if (!service.rimeEngine.isAsciiMode()) {
            // 回到中文/日文：按用户的「全角／半角」选择回写标点宽度。
            // 过去只恢复 full_shape（且取自 user.yaml），与菜单显示用的是两套状态，
            // 于是出现"显示半角、实际输出全角"。
            service.sessionController.applyPunctuationWidth(service.rimeEngine.isAsciiMode())
        }
        service.editorInputPolicy.choose(service.rimeEngine.isAsciiMode(), targetSchema)
        service.sessionController.persistSchemaOption("ascii_mode", service.rimeEngine.isAsciiMode())
        // 换了方案就在这里先取好新方案名与最终状态快照，和退出英文同一帧换上，避免主线程重复查引擎。
        val switchedAscii = service.rimeEngine.isAsciiMode()
        val switchedSchemaId = service.rimeEngine.getCurrentSchema()
        val switchedName = if (changesSchema) {
            SchemaManager.getSchemaDisplayName(service, switchedSchemaId) ?: switchedSchemaId
        } else null
        withContext(Dispatchers.Main) {
            // 显式同步 uiState.isAsciiMode（权威源 = rime 引擎状态快照），
            // 不依赖 updateUI 链路异步回写，避免键盘 UI 与 rime 状态脱钩。
            val ascii = switchedAscii
            val schemaId = switchedSchemaId
            FileLogger.i(XimeInputMethodService.TAG, "switchInputMethod: rime ascii=$ascii, ui before=${service.uiState.value.isAsciiMode}")
            service.uiState.value = service.uiState.value.copy(isAsciiMode = ascii,
                currentSchemaId = schemaId,
                schemaName = switchedName ?: service.uiState.value.schemaName)
            // 语言/中英切换后清空跨语言残留联想（如英文空格后的下一词联想切回九键中文），仅保留 @ 触发的邮箱后缀。
            service.predictionManager.invalidatePendingPredictions()
            service.keyRouter.clearEnglishNextWords()
            val curCand = service.candidateState.value
            val keepEmail = EmailSuffixes.isSuggestionList(curCand.associationCandidates)
            if (!keepEmail && (curCand.associationCandidates.isNotEmpty() || curCand.englishNextWordsPending || curCand.pendingEnglishText.isNotEmpty())) {
                service.candidateState.value = curCand.copy(
                    pendingEnglishText = "",
                    associationCandidates = emptyList(),
                    englishFirstCompletionPending = false,
                    englishCompletionUpdating = false,
                    englishNextWordsPending = false,
                    englishAutoCorrectionWord = null,
                    englishCorrectionWords = emptySet(),
                    englishPins = emptyList(),
                )
            }
            val keepHandwriting = changesSchema && handwritingOpen()
            if (changesSchema) {
                service.japaneseInputController.cancel()
                com.kingzcheung.xime.handwriting.HandwritingEngine.release()
                val model = service.keyboardViewModel
                model.discardTemporaryHandwriting()
                model.asciiStateMachine.reset()
                model.switchMain(com.kingzcheung.xime.keyboard.MainType.FULL)
                // All pending text was accepted above. Reset only the old T9 display/selection
                // state here, never queue an engine clear after the new schema is installed.
                service.t9Controller.resetDisplayAfterCommit()
                service.t9PartialSegments.clear()
                service.uiState.value = service.uiState.value.copy(
                    t9RightCandidateSelectedCount = 0, t9SelectedCandidatePinyin = "")
                service.sessionController.updateSchemaName()
            }
            if (!service.editorInputPolicy.scoped) SettingsPreferences.setCurrentSchema(service, schemaId,
                com.kingzcheung.xime.settings.InputModes.languageOf(schemaId, service.uiState.value.schemas))
            service.updateUI()
            // 主线程直接权威下发键盘布局切换（与 rime 状态一致），
            // 不依赖 Compose LaunchedEffect 侦测 uiState 后再异步 dispatch（部分机型调度延迟导致 UI 不更新）。
            service.keyboardViewModel.dispatch(
                com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(ascii, schemaId)
            )
            service.keyRouter.syncEnglishAutoShift()
            reopenHandwriting(keepHandwriting, target)
        }
        return true
    }
    
    /**
     * 设置页存了自定义布局：重新部署并切回当前方案。
     * 不挂在某个输入框上（与自定义短语同样做法）：部署要几秒，期间设置页换了焦点或键盘收起都会换一代输入会话，
     * 挂着旧会话的任务一碰引擎就被当作过期命令取消，提示「应用失败：Expired input command」（2026-10-31 平板）。
     */
    internal fun applyCustomLayouts() {
        service.inputCommands.submit(kind = "deploy") {
            val prefs = SettingsPreferences.getPrefsPublic(service)
            try {
                KeysConfigHelper.loadConfig(service)
                // 布局、双拼键位改过，方案的拼写规则就变了：模糊音补丁里抄的那份规则跟着重写，免得盖住新键位。
                runCatching { com.kingzcheung.xime.settings.SpellingPatches.sync(service) }
                    .onFailure { FileLogger.e(XimeInputMethodService.TAG, "Failed to sync spelling patches", it) }
                check(RimeConfigHelper.ensureDeployment(service)) { "方案部署失败" }
                val id = SettingsPreferences.getCurrentSchema(service)
                check(service.rimeEngine.switchSchema(id)) { "无法恢复当前输入方案" }
                withContext(Dispatchers.Main) {
                    service.sessionController.updateSchemaName()
                    service.updateUI()
                    prefs.edit().putString(com.kingzcheung.xime.settings.CustomKeyboardLayouts.STATUS, "布局已应用，可从中文输入模式选择").apply()
                }
            } catch (e: Exception) {
                prefs.edit().putString(com.kingzcheung.xime.settings.CustomKeyboardLayouts.STATUS, "已保存，但应用失败：${e.message}；可在「已安装的方案」点「重新部署(修复)」重试").apply()
            }
        }
    }

    /** 模糊音等拼写补丁已由设置页写好：增量部署改过的方案，再切回当前方案让会话用上新规则。 */
    internal fun applySpellingPatches() {
        // 同 [applyCustomLayouts]：不挂在输入框上，部署中换焦点不会让它半途作废。
        service.inputCommands.submit(kind = "deploy") {
            try {
                check(RimeConfigHelper.ensureDeployment(service)) { "方案部署失败" }
                val id = SettingsPreferences.getCurrentSchema(service)
                check(service.rimeEngine.switchSchema(id)) { "无法恢复当前输入方案" }
                withContext(Dispatchers.Main) {
                    service.sessionController.updateSchemaName()
                    service.updateUI()
                }
            } catch (e: Exception) {
                FileLogger.e(XimeInputMethodService.TAG, "Failed to apply spelling patches", e)
            }
        }
    }

    internal fun reloadConfig() {
        
        service.mainHandler.post {
            service.requestHideSelf(0)
            android.widget.Toast.makeText(service, "方案部署中...", android.widget.Toast.LENGTH_SHORT).show()
        }
        
        // 部署投递到 key-processing 队列：与按键/切换同队列串行执行，
        // 部署期间输入/切换操作排队等待，完成后自动恢复，
        // 不再因 rimeLock 被部署占用而失败或静默丢弃。
        service.keyRouter.postRimeJob {
            try {
                KeysConfigHelper.loadConfig(service)
                // 重新加载配色方案（用户可能在 xime.custom.yaml 中修改了 color_schemes）
                KeyboardThemes.reload(service)
                
                check(RimeConfigHelper.redeploy(service)) { "方案部署失败，输入会话未就绪" }

                // 部署完成后重新加载配置（Rime 可能在部署过程中改写文件）
                KeysConfigHelper.loadConfig(service)
                KeyboardThemes.reload(service)
                
                val availableSchemas = service.rimeEngine.getAvailableSchemas()
                
                val savedSchema = SettingsPreferences.getCurrentSchema(service)
                if (savedSchema in availableSchemas) {
                    applyPageSizeSetting(savedSchema)
                    service.rimeEngine.switchSchema(savedSchema)
                } else {
                    FileLogger.w(XimeInputMethodService.TAG, "Schema $savedSchema not found in available schemas")
                }
                
                // 直接在 key-processing 线程同步读取 name，避免嵌套协程的时序问题
                val currentSchemaId = service.rimeEngine.getCurrentSchema()
                val schemaName = SchemaManager.getSchemaDisplayName(
                    service, currentSchemaId
                ) ?: currentSchemaId

                val problem = RimeConfigHelper.deploymentProblem(service)
                withContext(Dispatchers.Main) {
                    service.uiState.value = service.uiState.value.copy(
                        schemaName = schemaName,
                        currentSchemaId = currentSchemaId,
                    )
                    service.updateUI()
                    android.widget.Toast.makeText(service, if (problem.isEmpty()) "方案部署完成"
                        else "方案部署完成，有方案没编译成功，详情见「已安装的方案」", android.widget.Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                FileLogger.e(XimeInputMethodService.TAG, "Failed to reload config", e)
                if (RimeConfigHelper.deploymentProblem(service).isEmpty()) RimeConfigHelper.recordFailure(service, e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(service, "方案部署失败，到「已安装的方案」点「重新部署(修复)」可看原因", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    
    internal fun openSettings(route: String? = null) {
        // 菜单「设置」不带页面时进设置首页：在设置自己的测试框里点也照样跳（以前直接 return，菜单一关什么也没有），
        // 设置已经开着时也不停在上次那一页（11-03 平板）。
        try {
            val options = android.app.ActivityOptions.makeCustomAnimation(service, 0, 0).toBundle()
            service.startActivity(settingsActivityIntent(service, route ?: com.kingzcheung.xime.ui.settings.SettingsRoutes.Main), options)
        } catch (e: Exception) {
            FileLogger.e(XimeInputMethodService.TAG, "Failed to open settings", e)
        }
    }
    
    private val editorCursor = EditorCursor()
    private val selectAllGuard = SelectAllGuard(log = { message ->
        val info = service.currentInputEditorInfo
        // 密码框不记长度。
        if (!EditorInfoClassifier.isSecretEditor(info)) FileLogger.w(XimeInputMethodService.TAG,
            "SelectAll ${info?.packageName} type=0x${Integer.toHexString(info?.inputType ?: 0)} " +
                "options=0x${Integer.toHexString(info?.imeOptions ?: 0)} $message")
    })
    private val editorPaste = EditorPaste(
        readClipboardText = { service.clipboardTextForPaste() },
        commit = { text -> service.commitPastedText(text); service.hideClipboardSuggestionsAfterPaste() },
        schedule = { delay, check -> service.mainHandler.postDelayed(check, delay) },
        unschedule = { check -> service.mainHandler.removeCallbacks(check) },
        log = { message ->
            val info = service.currentInputEditorInfo
            FileLogger.w(XimeInputMethodService.TAG, "Paste ${info?.packageName} type=0x${Integer.toHexString(info?.inputType ?: 0)} $message")
        },
    )
    private val pendingCursorSteps = PendingCursorSteps()
    private val japaneseKanaComposer = JapaneseKanaComposer()
    private var japaneseKanaSession = Long.MIN_VALUE

    internal fun resetEditorSelection() = editorCursor.resetSelection()

    internal fun handleJapaneseKanaAction(action: JapaneseKanaAction) {
        if (service.editorInputPolicy.locksNativeInput) return
        val original = service.currentInputConnection ?: return
        val inputSession = service.uiState.value.inputSessionId
        val profileId = service.uiState.value.currentSchemaId
        service.keyRouter.postRimeJob {
            if (service.currentInputConnection !== original || service.uiState.value.inputSessionId != inputSession ||
                service.rimeEngine.getCurrentSchema() != profileId || service.rimeEngine.isAsciiMode()) return@postRimeJob
            val profile = com.kingzcheung.xime.settings.InputProfiles.current(profileId)
            if (profile.scheme != com.kingzcheung.xime.settings.InputScheme.KANA ||
                profile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD) return@postRimeJob
            if (japaneseKanaSession != inputSession) {
                japaneseKanaComposer.reset()
                japaneseKanaSession = inputSession
            }
            service.japaneseInputController.prepareKana(action == JapaneseKanaAction.Modify)
            val before = service.rimeEngine.getInput()
            var result: RimeProcessResult? = null
            val committed = StringBuilder()
            when (action) {
                is JapaneseKanaAction.Input -> {
                    if (action.romaji !in japaneseKanaRomaji) return@postRimeJob
                    var allProcessed = true
                    for (char in action.romaji) {
                        val next = service.rimeEngine.processQueuedKeyAndGetResult(char.code, 0)
                        result = next
                        committed.append(next.committedText)
                        if (!next.processed) { allProcessed = false; break }
                    }
                    if (allProcessed) japaneseKanaComposer.recordInput(before, action.romaji, result?.inputText.orEmpty(), committed.isNotEmpty())
                    else japaneseKanaComposer.reset()
                }
                JapaneseKanaAction.Modify -> {
                    if (japaneseKanaComposer.replacement(before) == null && before.isNotEmpty()) {
                        val boundary = service.rimeEngine.previousJapaneseBoundary(before)
                        japaneseKanaComposer.recordInput(before.take(boundary), before.drop(boundary), before, false)
                    }
                    val replacement = japaneseKanaComposer.replacement(before) ?: return@postRimeJob
                    // 整体改写引擎中的未提交编码，不发送退格，绝不删除宿主里已经上屏的字。
                    if (!service.rimeEngine.setInput(replacement.input)) return@postRimeJob
                    result = service.rimeEngine.getProcessResult(true)
                    committed.append(result.committedText)
                    if (committed.isEmpty()) japaneseKanaComposer.recordReplacement(replacement, result.inputText)
                    else japaneseKanaComposer.reset()
                }
            }
            val finalResult = result ?: return@postRimeJob
            val transformed = service.candidateTransform.transformFor(finalResult)
            withContext(Dispatchers.Main) {
                if (service.currentInputConnection !== original || service.uiState.value.inputSessionId != inputSession ||
                    service.uiState.value.currentSchemaId != profileId) return@withContext
                if (committed.isNotEmpty()) service.commitText(committed.toString())
                service.sessionController.updateUIWithResult(
                    transformed?.let { finalResult.copy(candidates = it.candidates.toTypedArray()) } ?: finalResult,
                    transformed?.actions ?: emptyList(),
                )
            }
        }
    }

    /** 日语读音正显示着（不在英数、键盘自己的输入框里）。 */
    internal fun japaneseReadingOnScreen(): Boolean {
        val state = service.uiState.value
        if (state.isAsciiMode || !state.inputProfile.capabilities.japaneseConversion || state.inputTarget.isInternal) return false
        return service.candidateState.value.let { it.isComposing || it.inputText.isNotEmpty() }
    }

    /** 长按空格、底部留白滑动移光标：日语打字中按假名移动读音里的光标。 */
    internal fun moveJapaneseReadingCaret(steps: Int): Boolean {
        if (steps == 0 || !japaneseReadingOnScreen()) return false
        service.keyRouter.postRimeJob("japanese_caret") { service.japaneseInputController.moveCaret(steps) }
        return true
    }

    /** 已在按键队列中，不能再次排队。 */
    internal suspend fun moveJapaneseCursorFromKeyQueue(steps: Int) {
        val original = service.currentInputConnection ?: return
        val owner = service.uiState.value.inputSessionId
        withContext(Dispatchers.Main) {
            if (service.currentInputConnection === original && service.uiState.value.inputSessionId == owner) {
                editorCursor.move(original, steps, selecting = false)
            }
        }
    }

    /**
     * [preeditKey] 标记手势类光标移动（键盘滑动、空格滑动）。手势按下时界面可能还没认出组合
     * （九键解码慢时常见），排队执行时却已在拼音：此时与按下时就在拼音一样转为编码内移动，
     * 编码内移动不可用时放弃这一步——绝不把未完成的拼音定格进输入框，也不清空 Rime。
     * 工具栏等明确的编辑命令不传 [preeditKey]，沿用原行为。
     */
    // 内部输入框每次新建连接会让 EditorCursor 当成换了输入框而丢掉选择锚点，同一输入框复用一个连接。
    private var internalConnection: Pair<android.widget.EditText, InputConnection>? = null

    internal fun internalConnectionFor(editor: android.widget.EditText): InputConnection? =
        internalConnection?.takeIf { it.first === editor }?.second
            ?: editor.onCreateInputConnection(android.view.inputmethod.EditorInfo())?.also { internalConnection = editor to it }

    private fun editCursor(finishComposition: Boolean = true, preeditKey: (() -> String?)? = null, action: (InputConnection) -> Unit) {
        val target = service.uiState.value.inputTarget
        if (target.isInternal) {
            val editor = target.editText() ?: return // Never fall back to the host when an internal editor owns input.
            val connection = internalConnectionFor(editor) ?: return
            editorCursor.observeSelection(connection, editor.selectionStart, editor.selectionEnd)
            action(connection)
            return
        }
        internalConnection = null
        val original = service.currentInputConnection ?: return
        val inputSession = service.uiState.value.inputSessionId
        service.keyRouter.postRimeJob {
            val endCompositionT9 = withContext(Dispatchers.Main) {
                // 焦点/会话检查与清理必须在同一个主线程任务内，中间不可挂起，
                // 否则队列里旧输入框的编辑操作可能清掉新输入框的组合串。
                if (service.currentInputConnection !== original || service.uiState.value.inputSessionId != inputSession ||
                    service.uiState.value.inputTarget.isInternal) {
                    return@withContext null
                }
                val composing = service.candidateState.value.let { it.isComposing || it.inputText.isNotEmpty() }
                if (preeditKey != null && composing) {
                    preeditKey()?.let { service.compositionEditHost.handleCursorMove(it) }
                    return@withContext null
                }
                val preserveComposition = finishComposition &&
                    TerminalEditor.inputTextLocation(service) == SettingsPreferences.INPUT_TEXT_INPUT_BOX &&
                    service.candidateState.value.isComposing
                if (preserveComposition) {
                    service.finishComposingInputBoxKeepingText()
                }
                action(original)
                if (preserveComposition) isT9Schema(service.uiState.value.currentSchemaId) else null
            }
            if (endCompositionT9 != null) {
                service.rimeEngine.endQueuedComposition(endCompositionT9)
                withContext(Dispatchers.Main) {
                    if (service.currentInputConnection === original && service.uiState.value.inputSessionId == inputSession) {
                        service.updateUI()
                    }
                }
            }
        }
    }

    /**
     * 空格上下滑、实体键盘上下键之外的“上/下”：与编辑面板的上下键同一规则，多行框按宿主排版的视觉行，
     * 单行框只在文本内移动（审计 F11：以前自动折行的长段落一下跳到段首/段尾）。
     */
    internal fun moveEditorCursorVertical(steps: Int, selecting: Boolean = false, onStep: () -> Unit = {}) =
        editCursor(preeditKey = { "preedit_cursor:${if (steps < 0) "start" else "end"}" }) { connection ->
            if (terminalTakesKeys(connection)) {
                // 终端里上下键就是翻命令历史，原样发出去。
                TerminalEditor.sendKeys(connection, if (steps < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN, abs(steps), onStep)
                return@editCursor
            }
            val multiLine = editorIsMultiLine()
            val lines = internalEditorLines()
            repeat(abs(steps).coerceAtMost(1000)) {
                if (!editorCursor.moveLine(connection, steps.sign, selecting, multiLine, lines)) return@editCursor
                onStep()
            }
        }

    /**
     * 拖动、空格上下滑移光标时按终端发原始方向键：真终端才这样。声明 TYPE_NULL、读得出文字的文本框
     * （[TerminalEditor.readableTextBox]）按普通输入框移，到头就停，不往文末再发右键把键盘收起（#403）。
     */
    private fun terminalTakesKeys(ic: InputConnection): Boolean {
        if (!service.isTerminalEditor()) return false
        val inputType = service.currentInputEditorInfo?.inputType ?: return true
        return !TerminalEditor.readableTextBox(inputType, ic)
    }

    internal fun observeEditorSelection(start: Int, end: Int) {
        service.currentInputConnection?.let {
            editorCursor.observeSelection(it, start, end)
            selectAllGuard.selectionReported(it, start, end)
        }
    }

    /** Main thread, called inside the existing key FIFO; never enqueue a second cursor job. */
    internal fun moveHardwareCursor(event: KeyEvent) {
        selectAllGuard.cancel()
        val target = service.uiState.value.inputTarget
        val internalEditor = target.editText()
        val ic = if (target.isInternal) {
            internalEditor?.let(::internalConnectionFor) ?: return
        } else service.currentInputConnection ?: return
        if (internalEditor != null) editorCursor.observeSelection(ic, internalEditor.selectionStart, internalEditor.selectionEnd)
        // 终端读不到文字，下面的文内移动永远原地不动；方向键连同 Shift/Ctrl 交给终端自己处理。
        if (!target.isInternal && service.isTerminalEditor()) return TerminalEditor.forward(ic, event)
        editorCursor.movePhysical(ic, event.keyCode, event.isShiftPressed,
            byWord = event.isCtrlPressed, toBoundary = event.isAltPressed || event.isMetaPressed,
            lines = internalEditor?.takeIf { target.isInternal }?.let(::InternalEditorLines))
    }

    /**
     * 拖动移光标（长按空格、键盘区滑动）的每一格。每格仍排一个队列任务，但轮到的任务把攒下的格子一次做完，
     * 见 [PendingCursorSteps]：宿主回话慢时不再一格等一格（用户 10-31：长按空格滑动延迟很大）。
     */
    internal fun moveEditorCursor(steps: Int, selecting: Boolean = false, onStep: () -> Unit = {}) {
        if (steps == 0) return
        val session = service.uiState.value.inputSessionId
        pendingCursorSteps.add(steps, selecting, session)
        editCursor(preeditKey = { pendingCursorSteps.drainNet(session)?.let { "preedit_cursor:$it" } }) { ic ->
            for (run in pendingCursorSteps.drain(session)) {
                if (terminalTakesKeys(ic)) TerminalEditor.sendKeys(ic,
                    if (run.steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT, abs(run.steps), onStep)
                else editorCursor.moveWithFeedback(ic, run.steps, run.selecting, onStep)
            }
        }
    }



    /**
     * 编辑面板的「复制」。先交给应用；应用不接复制菜单（有的应用自己画的编辑器，选区是应用自己选的，
     * 剪切能用、复制没反应，用户 11-09 转述 MT 管理器）时，键盘把选中的字写进系统剪贴板。
     */
    private fun copySelection(connection: InputConnection) {
        if (connection.performContextMenuAction(android.R.id.copy)) return
        // 密码框不让复制是应用有意的，键盘不替它复制。
        if (com.kingzcheung.xime.settings.IncognitoState.passwordField) return
        val selected = connection.getSelectedText(InputConnection.GET_TEXT_WITH_STYLES)?.takeIf { it.isNotEmpty() } ?: return
        runCatching {
            val clipboard = service.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText(null, selected))
        }.onFailure { Log.w("ImeSchemaController", "Could not copy the selection", it) }
    }

    /**
     * 编辑面板的「剪切」。先交给应用；应用不接剪切菜单时，键盘把选中的字写进系统剪贴板再删掉（和 [copySelection] 同一规则）。
     */
    private fun cutSelection(connection: InputConnection) {
        if (connection.performContextMenuAction(android.R.id.cut)) return
        if (com.kingzcheung.xime.settings.IncognitoState.passwordField) return
        val selected = connection.getSelectedText(InputConnection.GET_TEXT_WITH_STYLES)?.takeIf { it.isNotEmpty() } ?: return
        val copied = runCatching {
            val clipboard = service.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText(null, selected))
        }.onFailure { Log.w("ImeSchemaController", "Could not cut the selection", it) }.isSuccess
        // 没写进剪贴板就不删，免得字丢了。
        if (copied) connection.commitText("", 1)
    }

    /** 粘贴：先交给应用，应用不接或没粘上时输入法读剪贴板上屏，见 [EditorPaste]。键盘自己的输入框照旧交给它自己。 */
    private fun pasteClipboard(connection: InputConnection, plain: Boolean) {
        service.dismissPredictionsForPaste()
        if (service.uiState.value.inputTarget.isInternal) {
            val accepted = connection.performContextMenuAction(if (plain) android.R.id.pasteAsPlainText else android.R.id.paste)
            if (accepted) service.hideClipboardSuggestionsAfterPaste()
            return
        }
        val session = service.uiState.value.inputSessionId
        val pasted = editorPaste.paste(connection, plain) {
            service.currentInputConnection === connection && service.uiState.value.inputSessionId == session &&
                !service.uiState.value.inputTarget.isInternal && !service.candidateState.value.isComposing
        }
        if (pasted) service.hideClipboardSuggestionsAfterPaste()
        else if (plain) Toast.makeText(service, "剪贴板里没有文字", Toast.LENGTH_SHORT).show()
    }

    // 编辑面板的所有动作与选择、移光标同一个按键队列、同一个输入框，按点的顺序执行（审计 F05：
    // 以前全选/复制/剪切/粘贴/撤销直接作用于当前连接，排在前面的扩选还没执行就剪了旧选区）。
    internal fun handleToolbarEditingAction(action: String) {
        if (service.currentInputConnection == null) return
        PairedSymbols.invalidatePendingCaretCheck()
        if (action != "select_all") selectAllGuard.cancel()
        if (service.isTerminalEditor() && !selectsInTerminalTypedTextBox(action)) {
            val key = TerminalEditor.keyForEditingAction(action)
            when {
                key != null -> editCursor { TerminalEditor.sendKeys(it, key) }
                action == "paste" || action == "paste_plain" -> editCursor { service.pasteIntoTerminal() }
                // 复制交给宿主：有自己选区的终端会处理，不处理也不出错。撤销（Ctrl+Z 会挂起前台程序）、
                // 剪切、全选和选择模式在终端里没有意义，不发任何东西。
                // 类型声明缺失文本类别的文本框（如谷歌通讯录 0x2060）读得出光标：没选字就不发，避免清空剪贴板。
                action == "copy" -> editCursor { if (!it.hasEmptySelection()) it.performContextMenuAction(android.R.id.copy) }
            }
            return
        }
        when (action) {
            "undo", "redo" -> editCursor { service.sendUndoShortcut(it, redo = action == "redo") }
            "forward_delete" -> editCursor { TerminalEditor.sendKeys(it, KeyEvent.KEYCODE_FORWARD_DEL) }
            // Ctrl+回车：发送（见 EnterKeyAction.ctrlEnter）。
            "send" -> editCursor { service.keyRouter.performIdleEnter(it, ctrl = true) }
            // 语音松手自动发送：严格单次触发，禁用 500ms 延迟补发回车，防止慢清框宿主重复发送。
            "voice_send" -> editCursor { service.keyRouter.performIdleEnter(it, ctrl = true, allowDelayedFallback = false) }
            // Shift+回车：换行，不管应用把回车设成什么（见 EnterKeyAction.shiftEnter）。
            "newline" -> editCursor { service.keyRouter.performIdleEnter(it, shift = true) }
            "select_all" -> editCursor { selectAllGuard.selectAll(it) }
            "copy" -> editCursor { copySelection(it) }
            "cut" -> editCursor { cutSelection(it) }
            "paste", "paste_plain" -> editCursor { pasteClipboard(it, plain = action == "paste_plain") }
            "select_begin" -> editCursor { editorCursor.beginSelection(it) }
            "select_end" -> editCursor(finishComposition = false) { editorCursor.endSelection(it) }
            "select_reset" -> editCursor(finishComposition = false) { editorCursor.resetSelection() }
            "home", "end", "select_paragraph_start", "select_paragraph_end" -> editCursor {
                editorCursor.moveToParagraphBoundary(it, toEnd = action.endsWith("end"), selecting = action.startsWith("select_"))
            }
            "doc_start", "doc_end" -> editCursor {
                editorCursor.moveToDocumentBoundary(it, toEnd = action == "doc_end")
            }
            "arrow_left", "arrow_right", "select_arrow_left", "select_arrow_right" -> editCursor {
                editorCursor.move(it, if (action.endsWith("left")) -1 else 1, action.startsWith("select_"))
            }
            "line_start", "line_end", "select_line_start", "select_line_end" -> editCursor {
                editorCursor.moveToLineBoundary(it, toEnd = action.endsWith("end"), selecting = action.startsWith("select_"),
                    lines = internalEditorLines())
            }
            "arrow_up", "arrow_down", "select_arrow_up", "select_arrow_down" -> editCursor {
                editorCursor.moveLine(it, if (action.endsWith("up")) -1 else 1, action.startsWith("select_"), editorIsMultiLine(),
                    internalEditorLines())
            }
        }
    }

    /** 见 [TerminalEditor.editsLikeTextBox]。全选、开始选择时记一行（只记应用包名、输入类型和走了哪条路），真机核对用。 */
    private fun selectsInTerminalTypedTextBox(action: String): Boolean {
        val connection = service.currentInputConnection ?: return false
        val info = service.currentInputEditorInfo ?: return false
        val textBox = TerminalEditor.editsLikeTextBox(action, info.inputType, connection)
        if (action == "select_all" || action == "select_begin")
            FileLogger.w(XimeInputMethodService.TAG, "Terminal-type editor ${info.packageName} " +
                "type=0x${Integer.toHexString(info.inputType)}: $action ${if (textBox) "as text box" else "unreadable, as terminal"}")
        return textBox
    }

    /**
     * 键盘自己的输入框（剪贴板编辑、新增固定、剪贴板搜索）：上下、行首行尾按它自己的排版设选区。
     * 它们在没有窗口焦点的键盘窗口/悬浮窗里，发过去的方向键会被系统丢掉；应用的输入框为 null，照旧。
     */
    private fun internalEditorLines(): EditorCursor.VisualLines? =
        service.uiState.value.inputTarget.takeIf { it.isInternal }?.editText()?.let(::InternalEditorLines)

    /** 只有声明多行的文本框才交给宿主按视觉行移动；单行框里宿主的上下键可能移走焦点。 */
    private fun editorIsMultiLine(): Boolean {
        val target = service.uiState.value.inputTarget
        val type = if (target.isInternal) target.editText()?.inputType else service.currentInputEditorInfo?.inputType
        return type != null && type and android.text.InputType.TYPE_MASK_CLASS == android.text.InputType.TYPE_CLASS_TEXT &&
            type and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
    }

    @Volatile private var lastAppliedPageSizeKey: String? = null

    internal fun applyPageSizeSetting(schemaId: String) {
        val userPageSize = SettingsPreferences.getPageSize(service)
        if (userPageSize > 0) {
            val key = "${service.rimeEngine.currentSessionGeneration()}:$schemaId:$userPageSize"
            if (key == lastAppliedPageSizeKey) return
            if (service.rimeEngine.setPageSize(schemaId, userPageSize)) {
                lastAppliedPageSizeKey = key
            }
        }
    }

    internal fun toggleRadicalLookup() {
        if (service.editorInputPolicy.locksNativeInput) return
        if (service.uiState.value.isRadicalLookupMode || radicalLookupSession != null) {
            exitRadicalLookup()
            return
        }
        val prevHandwriting = handwritingOpen()
        val prevAscii = service.uiState.value.isAsciiMode
        val prevSchema = service.uiState.value.currentSchemaId
            .takeIf { it.isNotEmpty() }
            ?: service.rimeEngine.getCurrentSchema().takeIf { it.isNotEmpty() }
            ?: SettingsPreferences.getCurrentSchema(service)
        val prevSchemaName = service.uiState.value.schemaName
            .ifEmpty { SchemaManager.getSchemaDisplayName(service, prevSchema) ?: prevSchema }

        val dpScheme = com.kingzcheung.xime.settings.DoublePinyinSchemes.resolveForSchema(
            service, prevSchema, prevSchemaName
        )
        // 自带合并键盘的双拼（如乱序十七）退回 26 键全拼拆字，其余双拼（含九键/14键/自建合并布局/外部导入双拼辅助码方案）
        // 统一在 26 键上按该双拼键位输入部件并保留双拼键位提示。
        val activeScheme = dpScheme?.takeIf { it.ownLayout == null }
        val displaySchemaId = if (activeScheme != null) {
            activeScheme.id
        } else {
            "rime_ice"
        }

        val session = RadicalLookupSession(
            prevSchemaId = prevSchema,
            prevSchemaName = prevSchemaName,
            prevAsciiMode = prevAscii,
            prevHandwriting = prevHandwriting,
            activeScheme = activeScheme,
            displaySchemaId = displaySchemaId,
        )
        radicalLookupSession = session

        // 清空可能残留的 Rime 未上屏组合，不切换 Rime 方案，零延迟进入拼字模式。
        service.keyRouter.postRimeJob {
            service.rimeEngine.clearQueuedComposition()
            com.kingzcheung.xime.radical.RadicalLookupEngine.preload(service, activeScheme)
        }

        val model = service.keyboardViewModel
        model.closeOverlay()
        model.setCandidatePageExpanded(false)
        com.kingzcheung.xime.handwriting.HandwritingEngine.release()
        model.discardTemporaryHandwriting()
        model.asciiStateMachine.reset()
        model.switchMain(com.kingzcheung.xime.keyboard.MainType.FULL)
        model.dispatch(com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(false, displaySchemaId))
        service.sessionController.resetGlideTracking()
        service.endGlidePreview()
        service.endComposingInputBox()
        service.candidateState.value = CandidateState()
        service.uiState.value = service.uiState.value.copy(
            isRadicalLookupMode = true,
            isAsciiMode = false,
            currentSchemaId = displaySchemaId,
            schemaName = RADICAL_LOOKUP_LABEL,
        )
    }

    internal fun exitRadicalLookup() {
        val ret = radicalLookupSession
        radicalLookupSession = null
        service.sessionController.resetGlideTracking()
        service.endGlidePreview()
        service.endComposingInputBox()
        service.keyboardViewModel.setCandidatePageExpanded(false)
        service.candidateState.value = CandidateState()
        if (ret == null) {
            if (service.uiState.value.isRadicalLookupMode) {
                service.uiState.value = service.uiState.value.copy(isRadicalLookupMode = false)
            }
            return
        }
        val targetSchema = ret.prevSchemaId.ifEmpty { SettingsPreferences.getCurrentSchema(service) }
        val restoreHandwritingSchema = isHandwritingSchema(targetSchema)
        val model = service.keyboardViewModel
        model.asciiStateMachine.reset()
        if (restoreHandwritingSchema) {
            model.switchMain(com.kingzcheung.xime.keyboard.MainType.HANDWRITING)
        } else {
            model.switchMain(com.kingzcheung.xime.keyboard.MainType.FULL)
            model.dispatch(com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(ret.prevAsciiMode, targetSchema))
            if (ret.prevHandwriting) model.enterTemporaryHandwriting()
        }
        service.uiState.value = service.uiState.value.copy(
            isRadicalLookupMode = false,
            isAsciiMode = ret.prevAsciiMode,
            currentSchemaId = targetSchema,
            schemaName = ret.prevSchemaName,
        )
        service.sessionController.updateSchemaName()
    }

    internal fun hasRadicalInput(): Boolean = radicalLookupSession?.input?.isNotEmpty() == true

    internal fun handleRadicalKey(
        key: String,
        isShifted: Boolean,
        hardwareEvent: android.view.KeyEvent?,
    ): Boolean {
        val session = radicalLookupSession ?: return false
        val allowSemi = session.activeScheme?.usesSemicolon == true
        val lower = if (key.length == 1) key[0].lowercaseChar() else null

        if (lower != null && (lower in 'a'..'z' || lower == '\'' || (allowSemi && lower == ';' && session.input.isNotEmpty()))) {
            if (isShifted && hardwareEvent == null) {
                service.keyboardViewModel.onCharacterTyped()
            }
            if (lower != '\'') {
                service.sessionController.recordTypedLetters(1, fromGlide = false)
            }
            session.segments.add(RadicalInputSegment(lower.toString(), fromGlide = false))
            session.input = session.segments.joinToString("") { it.code }
            refreshRadicalCandidates(session)
            return true
        }

        return when (key) {
            "delete" -> {
                if (session.input.isEmpty()) return false
                val deleteGlideBySyllable = SettingsPreferences.getPrefsPublic(service).getBoolean(
                    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.DELETE_CHINESE_GLIDE_CHARACTER_KEY,
                    false,
                )
                val last = session.segments.lastOrNull()
                if (last != null) {
                    if (last.fromGlide && deleteGlideBySyllable) {
                        session.segments.removeAt(session.segments.lastIndex)
                    } else if (last.code.length <= 1) {
                        session.segments.removeAt(session.segments.lastIndex)
                    } else {
                        session.segments[session.segments.lastIndex] = last.copy(code = last.code.dropLast(1))
                    }
                    session.input = session.segments.joinToString("") { it.code }
                } else {
                    session.input = session.input.dropLast(1)
                }
                refreshRadicalCandidates(session)
                true
            }
            "clear_composition", "clear_all", "clear_composition_undoable", "clear_candidates_and_associations" -> {
                if (session.input.isEmpty()) return false
                session.segments.clear()
                session.input = ""
                service.sessionController.resetGlideTracking()
                refreshRadicalCandidates(session)
                true
            }
            "space" -> {
                if (session.input.isEmpty()) return false
                val top = service.candidateState.value.candidates.firstOrNull()
                if (top != null) {
                    commitRadicalTextAndExit(top)
                }
                true
            }
            "enter" -> {
                if (session.input.isEmpty()) return false
                val raw = session.input
                commitRadicalTextAndExit(raw)
                true
            }
            "ime_switch" -> {
                exitRadicalLookup()
                false
            }
            else -> {
                if (session.input.isEmpty()) {
                    false
                } else {
                    val top = service.candidateState.value.candidates.firstOrNull()
                    if (top != null) {
                        commitRadicalTextAndExit(top)
                    } else {
                        exitRadicalLookup()
                    }
                    false
                }
            }
        }
    }

    internal fun selectRadicalCandidate(index: Int, global: Boolean): Boolean {
        val session = radicalLookupSession ?: return false
        if (session.input.isEmpty()) return false
        val state = service.candidateState.value
        val text = if (global) {
            state.expandedCandidates.getOrNull(index)?.text
        } else {
            state.candidates.getOrNull(index)
        } ?: return true
        commitRadicalTextAndExit(text)
        return true
    }

    private fun cleanRadicalGlideCode(raw: String, scheme: com.kingzcheung.xime.settings.DoublePinyinScheme?): String {
        val allowSemi = scheme?.usesSemicolon == true
        return buildString(raw.length) {
            for (ch in raw) {
                val c = ch.lowercaseChar()
                if (c in 'a'..'z' || (allowSemi && c == ';')) append(c)
            }
        }
    }

    internal fun previewRadicalGlideCode(
        code: String,
        isCurrent: () -> Boolean,
        onResult: (com.kingzcheung.xime.rime.RimeProcessResult) -> Unit,
    ) {
        val session = radicalLookupSession ?: return
        val cleaned = cleanRadicalGlideCode(code, session.activeScheme)
        if (cleaned.isEmpty()) return
        val combined = session.input + cleaned
        val rawDpPreedit = com.kingzcheung.xime.settings.SpellingPatches.doublePinyinRawPreedit(service)
        service.keyRouter.postRimeJob("radical_glide_preview") {
            if (!isCurrent() || radicalLookupSession !== session) return@postRimeJob
            val hits = com.kingzcheung.xime.radical.RadicalLookupEngine.lookup(
                service, combined, session.activeScheme, limit = 12
            )
            val rawPreedit = com.kingzcheung.xime.radical.RadicalLookupEngine.formatPreedit(
                rawInput = combined,
                scheme = session.activeScheme,
                rawDoublePinyinPreedit = rawDpPreedit,
                topFullDottedCode = hits.firstOrNull()?.fullDottedCode,
            )
            val displayPreedit = com.kingzcheung.xime.rime.editablePreeditText(
                rawPreedit, session.displaySchemaId, isAscii = false
            )
            val shown = com.kingzcheung.xime.rime.RimeProcessResult(
                processed = true,
                committedText = "",
                inputText = combined,
                preeditText = displayPreedit,
                candidates = hits.map { com.kingzcheung.xime.rime.RimeCandidate(it.text, it.comment) }.toTypedArray(),
                isAsciiMode = false,
                hasNextPage = hits.size > 6,
                hasPrevPage = false,
            )
            withContext(Dispatchers.Main) {
                if (isCurrent() && radicalLookupSession === session) {
                    onResult(shown)
                }
            }
        }
    }

    private fun splitRadicalGlideSyllables(
        rawCode: String,
        cleanedCode: String,
        scheme: com.kingzcheung.xime.settings.DoublePinyinScheme?,
        baseInput: String,
        topFullDottedCode: String?,
    ): List<String> {
        if (cleanedCode.isEmpty()) return emptyList()
        if (scheme != null) {
            val out = ArrayList<String>(cleanedCode.length / 2 + 1)
            var i = 0
            while (i < cleanedCode.length) {
                val end = minOf(i + 2, cleanedCode.length)
                out.add(cleanedCode.substring(i, end))
                i = end
            }
            return out
        }
        // 全拼：优先沿用滑行解码自带的 `'` 分隔；没有时按首选候选的全拼部件边界切音节
        if ('\'' in rawCode) {
            val parts = rawCode.split('\'').map { cleanRadicalGlideCode(it, null) }.filter { it.isNotEmpty() }
            if (parts.joinToString("") == cleanedCode && parts.isNotEmpty()) return parts
        }
        if (!topFullDottedCode.isNullOrEmpty()) {
            val finalInput = baseInput + cleanedCode
            val flatTop = topFullDottedCode.replace("'", "")
            if (flatTop.startsWith(finalInput)) {
                val out = ArrayList<String>()
                val buf = StringBuilder()
                var matched = 0
                for (ch in topFullDottedCode) {
                    if (ch == '\'') {
                        if (buf.isNotEmpty()) {
                            out.add(buf.toString())
                            buf.setLength(0)
                        }
                    } else {
                        if (matched >= finalInput.length) break
                        if (matched >= baseInput.length) buf.append(finalInput[matched])
                        matched++
                    }
                }
                if (buf.isNotEmpty()) out.add(buf.toString())
                if (out.joinToString("") == cleanedCode && out.isNotEmpty()) return out
            }
        }
        return listOf(cleanedCode)
    }

    internal fun submitRadicalGlideCode(code: String, previewToken: Long?) {
        val session = radicalLookupSession ?: run {
            previewToken?.let { service.finishGlidePreview(it, false) }
            return
        }
        val cleaned = cleanRadicalGlideCode(code, session.activeScheme)
        if (cleaned.isEmpty()) {
            previewToken?.let { service.finishGlidePreview(it, false) }
            return
        }
        val baseInput = session.input
        val gen = ++session.queryGeneration
        val rawDpPreedit = com.kingzcheung.xime.settings.SpellingPatches.doublePinyinRawPreedit(service)
        service.keyRouter.postRimeJob("radical_glide_code") {
            val finalInput = baseInput + cleaned
            val hits = com.kingzcheung.xime.radical.RadicalLookupEngine.lookup(
                service, finalInput, session.activeScheme, limit = 60
            )
            val topDotted = hits.firstOrNull()?.fullDottedCode
            val rawPreedit = com.kingzcheung.xime.radical.RadicalLookupEngine.formatPreedit(
                rawInput = finalInput,
                scheme = session.activeScheme,
                rawDoublePinyinPreedit = rawDpPreedit,
                topFullDottedCode = topDotted,
            )
            val displayPreedit = com.kingzcheung.xime.rime.editablePreeditText(
                rawPreedit, session.displaySchemaId, isAscii = false
            )
            val glideSyllables = splitRadicalGlideSyllables(code, cleaned, session.activeScheme, baseInput, topDotted)
            withContext(Dispatchers.Main) {
                if (radicalLookupSession !== session || session.queryGeneration != gen) {
                    previewToken?.let { service.finishGlidePreview(it, false) }
                    return@withContext
                }
                service.sessionController.recordTypedLetters(cleaned.count { it.isLetterOrDigit() }, fromGlide = true)
                for (syl in glideSyllables) {
                    session.segments.add(RadicalInputSegment(syl, fromGlide = true))
                }
                session.input = session.segments.joinToString("") { it.code }
                applyRadicalCandidateState(session.input, displayPreedit, hits, previewToken)
            }
        }
    }

    internal fun submitRadicalGlideCandidates(
        candidates: List<com.kingzcheung.xime.glide.GlideCandidate>,
        previewToken: Long?,
    ) {
        val session = radicalLookupSession ?: run {
            previewToken?.let { service.finishGlidePreview(it, false) }
            return
        }
        val cleanedPairs = candidates.take(6)
            .map { it.word to cleanRadicalGlideCode(it.word, session.activeScheme) }
            .filter { it.second.isNotEmpty() }
            .distinctBy { it.second }
        if (cleanedPairs.isEmpty()) {
            previewToken?.let { service.finishGlidePreview(it, false) }
            return
        }
        val baseInput = session.input
        val gen = ++session.queryGeneration
        val rawDpPreedit = com.kingzcheung.xime.settings.SpellingPatches.doublePinyinRawPreedit(service)
        service.keyRouter.postRimeJob("radical_glide_commit") {
            var chosenRaw = cleanedPairs.first().first
            var chosenCode = cleanedPairs.first().second
            var chosenHits = com.kingzcheung.xime.radical.RadicalLookupEngine.lookup(
                service, baseInput + chosenCode, session.activeScheme, limit = 60
            )
            if (chosenHits.isEmpty() && cleanedPairs.size > 1) {
                for ((altRaw, altCode) in cleanedPairs.drop(1)) {
                    val altHits = com.kingzcheung.xime.radical.RadicalLookupEngine.lookup(
                        service, baseInput + altCode, session.activeScheme, limit = 60
                    )
                    if (altHits.isNotEmpty()) {
                        chosenRaw = altRaw
                        chosenCode = altCode
                        chosenHits = altHits
                        break
                    }
                }
            }
            val finalInput = baseInput + chosenCode
            val topDotted = chosenHits.firstOrNull()?.fullDottedCode
            val rawPreedit = com.kingzcheung.xime.radical.RadicalLookupEngine.formatPreedit(
                rawInput = finalInput,
                scheme = session.activeScheme,
                rawDoublePinyinPreedit = rawDpPreedit,
                topFullDottedCode = topDotted,
            )
            val displayPreedit = com.kingzcheung.xime.rime.editablePreeditText(
                rawPreedit, session.displaySchemaId, isAscii = false
            )
            val glideSyllables = splitRadicalGlideSyllables(chosenRaw, chosenCode, session.activeScheme, baseInput, topDotted)
            withContext(Dispatchers.Main) {
                if (radicalLookupSession !== session || session.queryGeneration != gen) {
                    previewToken?.let { service.finishGlidePreview(it, false) }
                    return@withContext
                }
                service.sessionController.recordTypedLetters(chosenCode.count { it.isLetterOrDigit() }, fromGlide = true)
                for (syl in glideSyllables) {
                    session.segments.add(RadicalInputSegment(syl, fromGlide = true))
                }
                session.input = session.segments.joinToString("") { it.code }
                applyRadicalCandidateState(session.input, displayPreedit, chosenHits, previewToken)
            }
        }
    }

    private fun refreshRadicalCandidates(session: RadicalLookupSession, previewToken: Long? = null) {
        val input = session.input
        val gen = ++session.queryGeneration
        if (input.isEmpty()) {
            previewToken?.let { service.finishGlidePreview(it, false) }
            service.sessionController.resetGlideTracking()
            service.endComposingInputBox()
            service.keyboardViewModel.setCandidatePageExpanded(false)
            service.candidateState.value = CandidateState()
            return
        }
        val rawDpPreedit = com.kingzcheung.xime.settings.SpellingPatches.doublePinyinRawPreedit(service)
        service.keyRouter.postRimeJob {
            val hits = com.kingzcheung.xime.radical.RadicalLookupEngine.lookup(
                service, input, session.activeScheme, limit = 60
            )
            val rawPreedit = com.kingzcheung.xime.radical.RadicalLookupEngine.formatPreedit(
                rawInput = input,
                scheme = session.activeScheme,
                rawDoublePinyinPreedit = rawDpPreedit,
                topFullDottedCode = hits.firstOrNull()?.fullDottedCode,
            )
            val displayPreedit = com.kingzcheung.xime.rime.editablePreeditText(
                rawPreedit, session.displaySchemaId, isAscii = false
            )
            withContext(Dispatchers.Main) {
                if (radicalLookupSession !== session || session.queryGeneration != gen) {
                    previewToken?.let { service.finishGlidePreview(it, false) }
                    return@withContext
                }
                applyRadicalCandidateState(input, displayPreedit, hits, previewToken)
            }
        }
    }

    private fun applyRadicalCandidateState(
        input: String,
        displayPreedit: String,
        hits: List<com.kingzcheung.xime.radical.RadicalCandidate>,
        previewToken: Long?,
    ) {
        val glideRanges = service.sessionController.syncGlideUnderlineRanges(input, displayPreedit, isComposing = true)
        val texts = hits.map { it.text }
        val comments = hits.map { it.comment }
        val expanded = hits.map { com.kingzcheung.xime.rime.RimeCandidate(it.text, it.comment) }
        service.candidateState.value = CandidateState(
            inputText = input,
            preeditText = displayPreedit,
            candidates = texts,
            candidateComments = comments,
            isComposing = true,
            glideUnderlineRanges = glideRanges,
            hasNextPage = hits.size > 6,
            expandedCandidates = expanded,
            expandedCandidatesLoaded = true,
        )
        val codeInInputBox = TerminalEditor.inputTextLocation(service) == SettingsPreferences.INPUT_TEXT_INPUT_BOX
        if (codeInInputBox && !service.uiState.value.inputTarget.isInternal) {
            service.currentInputConnection?.let { ic ->
                val styled = service.sessionController.styledInputBoxComposing(displayPreedit)
                if (ic.setComposingText(styled, 1)) service.markInputBoxComposing(displayPreedit)
            }
        }
        previewToken?.let { service.finishGlidePreview(it, keepComposition = codeInInputBox) }
    }

    private fun commitRadicalTextAndExit(text: String) {
        if (text.isNotEmpty()) {
            val target = service.uiState.value.inputTarget
            if (target.isInternal) {
                target.replaceSelectionInEditor(text)
            } else {
                service.currentInputConnection?.let { ic ->
                    ic.commitText(text, 1)
                    service.finishComposingInputBoxKeepingText()
                }
                if (!service.isSecretEditor()) {
                    service.predictionManager.appendCommittedText(text)
                }
            }
        }
        exitRadicalLookup()
    }

    internal fun toggleHandwriting() {
        if (service.editorInputPolicy.locksNativeInput) return
        clearRadicalLookupState()
        val model = service.keyboardViewModel
        val currentPage = model.page.value
        if (currentPage is com.kingzcheung.xime.keyboard.KeyboardPage.Overlay &&
            currentPage.behind == com.kingzcheung.xime.keyboard.KeyboardPage.Main(com.kingzcheung.xime.keyboard.MainType.HANDWRITING)
        ) {
            // 手写上方盖着菜单/剪贴板等覆盖页时点手写图标：直接收起覆盖页回到手写。
            model.closeOverlay()
            return
        }
        if (model.exitTemporaryHandwriting()) {
            com.kingzcheung.xime.handwriting.HandwritingEngine.release()
            return
        }
        if (model.page.value == com.kingzcheung.xime.keyboard.KeyboardPage.Main(com.kingzcheung.xime.keyboard.MainType.HANDWRITING)) {
            switchSchema(service.previousSchemaId.ifEmpty { service.rimeEngine.getCurrentSchema() }.ifEmpty { "pinyin_simp" })
            return
        }
        val language = service.uiState.value.inputProfile.language
        // 中文、英文、日语都由内置汉字手写模型服务（英文取其中字母，假名拿它的输出比对模板），不需要公式模型
        val templateHandwriting = com.kingzcheung.xime.handwriting.HandwritingTemplates.Script.forLanguage(language)
            ?.available(service) == true
        val recognitionLanguage = com.kingzcheung.xime.handwriting.HandwritingLanguages.recognitionLanguageForKeyboard(language)
        if (recognitionLanguage == null && !templateHandwriting) {
            Toast.makeText(service, com.kingzcheung.xime.handwriting.HandwritingLanguages.unavailableMessage(language), Toast.LENGTH_SHORT).show()
            return
        }
        if (!templateHandwriting && !com.kingzcheung.xime.handwriting.HandwritingEngine.hasModel(service, recognitionLanguage!!)) {
            Toast.makeText(service, "请先下载手写模型", Toast.LENGTH_SHORT).show()
            // 直接打开手写模型的下载页；「模型管理」只列已安装的，没装时那里没有下载入口。
            service.startActivity(settingsActivityIntent(service, HANDWRITING_MODEL_DOWNLOAD_ROUTE))
            return
        }
        service.editorInputPolicy.choose(false)
        model.enterTemporaryHandwriting()
        if (service.isInputViewShown) service.restoreHandwritingFullscreen()
    }

    /**
     * [stayInHandwriting]：手写开着时换方案，新语言能手写就留在手写（换语言的老规矩）；
     * 从布局选择里点了布局时为 false，回到所选键盘（平板复现：手写时点 26 键仍停在手写）。
     * [quiet]：设置页已经说了换成什么（[com.kingzcheung.xime.settings.ImeSchemaRequests]），不再弹「已切换输入方案」。
     */
    internal fun switchSchema(schemaId: String, stayInHandwriting: Boolean = true, quiet: Boolean = false,
                              fromPending: Boolean = false) {
        if (service.editorInputPolicy.locksNativeInput) return
        clearRadicalLookupState()
        if (schemaId == com.kingzcheung.xime.settings.InputModes.ENGLISH) {
            service.keyRouter.postRimeJob {
                // 点的是「英文 · 直接输入」：记下这个选择，之后语言键切英文也用直接输入（不是单词方案）。
                if (!service.editorInputPolicy.scoped) InputModes.selectProfile(service, InputModes.ENGLISH, InputLanguage.ENGLISH)
                if (!service.rimeEngine.isAsciiMode() && !switchInputMethod(targetLanguage = InputLanguage.ENGLISH,
                        englishProfile = InputModes.ENGLISH)) return@postRimeJob
                val engineSchema = service.rimeEngine.getCurrentSchema()
                service.editorInputPolicy.choose(true, engineSchema)
                service.sessionController.persistSchemaOption("ascii_mode", true)
                withContext(Dispatchers.Main) {
                    val keepHandwriting = stayInHandwriting && handwritingOpen()
                    com.kingzcheung.xime.handwriting.HandwritingEngine.release()
                    service.keyboardViewModel.discardTemporaryHandwriting()
                    service.keyboardViewModel.asciiStateMachine.reset()
                    service.keyboardViewModel.switchMain(com.kingzcheung.xime.keyboard.MainType.FULL)
                    service.keyboardViewModel.dispatch(com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(true, engineSchema))
                    reopenHandwriting(keepHandwriting, InputLanguage.ENGLISH)
                    if (engineSchema.isNotEmpty() && !service.editorInputPolicy.scoped) SettingsPreferences.setCurrentSchema(service, engineSchema,
                        com.kingzcheung.xime.settings.InputModes.languageOf(engineSchema, service.uiState.value.schemas))
                    service.uiState.value = service.uiState.value.copy(isAsciiMode = true)
                    service.sessionController.updateSchemaName()
                    service.keyRouter.syncEnglishAutoShift()
                }
            }
            return
        }
        if (com.kingzcheung.xime.settings.InputModes.languageOf(schemaId, service.uiState.value.schemas) !in
            com.kingzcheung.xime.settings.LanguagePreferences.enabled(service)) return
        if (isHandwritingSchema(schemaId)) {
            // 检查手写模型文件是否已下载
            if (!com.kingzcheung.xime.handwriting.HandwritingEngine.hasModel(service)) {
                FileLogger.w(XimeInputMethodService.TAG, "Handwriting model not found, redirecting to download")
                android.widget.Toast.makeText(
                    service, "请先下载手写模型", android.widget.Toast.LENGTH_LONG
                ).show()
                service.startActivity(settingsActivityIntent(service, HANDWRITING_MODEL_DOWNLOAD_ROUTE))
                return
            }
            service.keyboardViewModel.discardTemporaryHandwriting()
            service.previousSchemaId = service.rimeEngine.getCurrentSchema()
            if (!service.editorInputPolicy.scoped) SettingsPreferences.setCurrentSchema(service, schemaId,
                        com.kingzcheung.xime.settings.InputModes.languageOf(schemaId, service.uiState.value.schemas))
            service.editorInputPolicy.choose(false, schemaId)
            service.keyboardViewModel.switchMain(com.kingzcheung.xime.keyboard.MainType.HANDWRITING)
            // 手写模型按"用键盘时加载"管理：切到手写方案即展示手写键盘，
            // 由 HandwritingKeyboardLayout 创建时（LaunchedEffect）负责加载，
            // 此处不重复加载（避免与布局初始化并发双 bind/load）
            service.sessionController.updateSchemaName()
            return
        }
        // 部署还在跑：切换会卡在引擎锁上，等部署完才动，中间什么都不显示（11-23 平板实测点了 18 秒才换、没转圈）。
        // 先转圈等着，部署完自动换上。
        if (com.kingzcheung.xime.rime.SchemaChangeApplier.applying.value || service.rimeEngine.isMaintaining()) {
            holdUntilPrepared(schemaId)
            return
        }
        // 显式选择语言方案与普通按键串行，成功后一次性更新引擎、页面和模式记忆。
        service.keyRouter.postRimeJob {
            try {
                val targetLanguage = InputModes.languageOf(schemaId, service.uiState.value.schemas)
                if (targetLanguage !in LanguagePreferences.enabled(service)) return@postRimeJob
                applyPageSizeSetting(schemaId)
                if (!service.rimeEngine.switchSchema(schemaId)) {
                    // 刚打开的方案还在部署（引擎在编译）：不是失败，记下来，好了自动换上。
                    val preparing = service.rimeEngine.isMaintaining() ||
                        com.kingzcheung.xime.rime.SchemaChangeApplier.applying.value
                    withContext(Dispatchers.Main) {
                        when {
                            preparing -> holdUntilPrepared(schemaId)
                            fromPending -> failPending(schemaId, RimeConfigHelper.deploymentProblem(service)
                                .ifEmpty { "方案还没应用好" } + "；一直不行到「已安装的方案」点「重新部署(修复)」")
                            else -> Toast.makeText(service, "方案还没应用好，请稍等再试；一直不行到「已安装的方案」点「重新部署(修复)」",
                                Toast.LENGTH_SHORT).show()
                        }
                    }
                    return@postRimeJob
                }
                // 英文是独立入口；选中中文/日语方案必须退出此前遗留的 ASCII 模式。
                service.rimeEngine.setOption("ascii_mode", false)
                service.editorInputPolicy.choose(false, schemaId)
                service.sessionController.persistSchemaOption("ascii_mode", false)
                // 同 switchInputMethod：长按语言列表从英文选别的语言时，名字和退出英文同一帧换上，不闪旧方案名。
                val switchedName = SchemaManager.getSchemaDisplayName(service, schemaId) ?: schemaId
                withContext(Dispatchers.Main) {
                    // 换上了（等着的那个，或者用户改点了别的能用的方案）：去掉「正在准备」。
                    clearPending()
                    val keepHandwriting = stayInHandwriting && handwritingOpen()
                    com.kingzcheung.xime.handwriting.HandwritingEngine.release()
                    val model = service.keyboardViewModel
                    model.discardTemporaryHandwriting()
                    model.asciiStateMachine.reset()
                    if (!service.editorInputPolicy.scoped) SettingsPreferences.setCurrentSchema(service, schemaId,
                        com.kingzcheung.xime.settings.InputModes.languageOf(schemaId, service.uiState.value.schemas))
                    service.uiState.value.schemas.firstOrNull { it.schemaId == schemaId && !service.editorInputPolicy.scoped }?.let {
                        com.kingzcheung.xime.settings.InputModes.selectProfile(service, it)
                    }
                    service.uiState.value = service.uiState.value.copy(isAsciiMode = false, currentSchemaId = schemaId,
                        schemaName = switchedName)
                    model.switchMain(com.kingzcheung.xime.keyboard.MainType.FULL)
                    model.dispatch(com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(false, schemaId))
                    reopenHandwriting(keepHandwriting, targetLanguage)
                    service.sessionController.updateSchemaName()
                    service.updateUI()
                    service.keyRouter.syncEnglishAutoShift()
                    if (!quiet) Toast.makeText(service, "已切换输入方案", Toast.LENGTH_SHORT).show()
                }
                // 显示状态同步后再回写标点宽度：此处 uiState 可能还残留英文态，
                // 显式 asciiMode=false，保证中文/日文方案按用户选择输出标点。
                service.sessionController.applyPunctuationWidth(asciiMode = false)
            } catch (e: Exception) {
                FileLogger.e(XimeInputMethodService.TAG, "Failed to switch schema", e)
            }
        }
    }
    
    /**
     * 点了还在部署的方案（刚打开，引擎正在编译它）：记下来，部署完自动换上。等的时候键盘上方一行「正在准备…」带转圈，
     * 当前键盘不盖住；部署失败或等太久就明说（用户 11-23：点了切换没反应，十几秒后才换过去，也不知道成没成）。
     * 只在主线程读写。
     */
    private var pendingSchema: String? = null
    private var pendingRevision = 0L
    private var pendingTimeout: kotlinx.coroutines.Job? = null

    private fun schemeName(schemaId: String) = SchemaManager.getSchemaDisplayName(service, schemaId) ?: schemaId

    private fun deploymentRevision(): Long =
        SettingsPreferences.getPrefsPublic(service).getLong(RimeConfigHelper.DEPLOYMENT_REVISION, 0L)

    private fun holdUntilPrepared(schemaId: String) {
        if (pendingSchema != schemaId) pendingRevision = deploymentRevision()
        pendingSchema = schemaId
        FileLogger.w(XimeInputMethodService.TAG, "switchSchema($schemaId) waits for deployment")
        service.uiState.value = service.uiState.value.copy(schemePreparing = schemeName(schemaId))
        pendingTimeout?.cancel()
        pendingTimeout = service.serviceScope.launch {
            kotlinx.coroutines.delay(PENDING_SWITCH_LIMIT_MS)
            if (pendingSchema == schemaId) failPending(schemaId, "准备了 3 分钟还没好，稍后再点一次")
        }
    }

    private fun clearPending() {
        pendingSchema = null
        pendingTimeout?.cancel()
        pendingTimeout = null
        if (service.uiState.value.schemePreparing != null) service.uiState.value = service.uiState.value.copy(schemePreparing = null)
    }

    private fun failPending(schemaId: String, reason: String) {
        clearPending()
        FileLogger.w(XimeInputMethodService.TAG, "pending switch to $schemaId failed: $reason")
        Toast.makeText(service, "「${schemeName(schemaId)}」没换上：$reason", Toast.LENGTH_LONG).show()
    }

    /** 部署完、键盘重新准备好（[XimeInputMethodService.initRimeEngine] 末尾）：有等着的方案就换上。 */
    internal fun resumePendingSwitch() {
        val id = pendingSchema ?: return
        clearPending()
        if (service.uiState.value.currentSchemaId == id && !service.uiState.value.isAsciiMode) return
        switchSchema(id, stayInHandwriting = false, fromPending = true)
    }

    /**
     * 一次方案部署做完（[com.kingzcheung.xime.rime.SchemaChangeApplier.finished]）。失败：等着的方案换不上，说原因。
     * 成功且没有叫键盘重新准备（部署版本号没变）：现在就换；变了的话等键盘准备好再换，免得和它抢着选方案。
     */
    internal fun deploymentFinished(usable: Boolean) {
        val id = pendingSchema ?: return
        if (!usable) failPending(id, RimeConfigHelper.deploymentProblem(service).ifEmpty { "部署没成功" } +
            "；可到「已安装的方案」点「重新部署(修复)」")
        else if (deploymentRevision() == pendingRevision && service.inputReadiness.ticket() != null) resumePendingSwitch()
    }

    private fun downloadSchema(schemaId: String) {
        service.serviceScope.launch(Dispatchers.IO) {
            service.notifyDeploymentStatus(true, "正在下载 $schemaId...")
            
            val success = SchemaConfigHelper.downloadSchema(service, schemaId)
            
            withContext(Dispatchers.Main) {
                if (success) {
                    // 下载好的方案自动编译进去（#340），不用再去设置里点。
                    com.kingzcheung.xime.rime.SchemaChangeApplier.request(service)
                    Toast.makeText(service, "$schemaId 下载成功，正在应用", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(service, "$schemaId 下载失败", Toast.LENGTH_SHORT).show()
                }
                service.notifyDeploymentStatus(false, "")
            }
        }
    }
    
    private fun updateKeyboardHeightPreview(heightDp: Int) {
        service.keyboardContainer.updateHeight(heightDp)
    }
    
    internal fun setKeyboardHeight(heightDp: Int) {
        val isLandscape = service.resources.configuration.screenWidthDp > service.resources.configuration.screenHeightDp
        SettingsPreferences.setKeyboardHeightDp(service, heightDp, isLandscape)
        service.uiState.value = service.uiState.value.copy(keyboardHeightDp = heightDp)
        Toast.makeText(service, "键盘高度已调整", Toast.LENGTH_SHORT).show()
    }

    internal fun toggleFloatingMode(enabled: Boolean, navBarDp: Int = 0, persist: Boolean = true) {
        service.restoreKeyboardDisplayMode(enabled, navBarDp, persist)
    }

    internal companion object {
        internal const val RADICAL_LOOKUP_SCHEMA_ID = "radical_pinyin"
        internal const val RADICAL_LOOKUP_LABEL = "拼字输入"
        /** 等部署最多这么久；首次编译大词库也就一两分钟。 */
        private const val PENDING_SWITCH_LIMIT_MS = 180_000L
    }
}
