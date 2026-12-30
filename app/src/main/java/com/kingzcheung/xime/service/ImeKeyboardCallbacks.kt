package com.kingzcheung.xime.service

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.rime.RimeProcessResult
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.KeyboardHeightProfiles
import com.kingzcheung.xime.ui.keyboard.KeyboardCallbacks
import com.kingzcheung.xime.ui.keyboard.DeleteDragSession
import com.kingzcheung.xime.ui.keyboard.DeleteHoldSession
import com.kingzcheung.xime.ui.keyboard.UndoCallbacks
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import com.kingzcheung.xime.util.FileLogger
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps sub-dp motion until the next whole offset, without accumulating debt at an edge. */
internal class FloatingDragAxis {
    private var remainder = 0f
    private var lastPosition: Int? = null

    fun move(current: Int, delta: Float, minimum: Int, maximum: Int): Int {
        if (lastPosition != current) remainder = 0f  // external reset / cancel / geometry change
        val position = (current + remainder + delta).coerceIn(minimum.toFloat(), maximum.toFloat())
        val next = position.roundToInt()
        remainder = position - next
        lastPosition = next
        return next
    }

    fun reset() { remainder = 0f; lastPosition = null }
}

/**
 * 构建键盘回调集合（KeyboardCallbacks）。
 *
 * 所有回调直接操作服务层状态与方法；service 内部成员对同模块可见（internal）。
 * 与原始实现在 onCreateInputView 内联构建的行为完全一致：
 * 浮动模式或屏幕几何变化时重建，拖动边界不能使用切换前的窗口高度。
 */
@Composable
internal fun rememberImeKeyboardCallbacks(
    service: XimeInputMethodService,
    floatingMinY: Int,
    state: InputUIState,
    effectiveScreenH: Int,
): KeyboardCallbacks {
    val view = LocalView.current
    val preeditEditor = remember(service) { ImePreeditEditor(service) }
    val sentenceEditor = remember(service) { ImeSentenceEditor(service) }
    val syllableSelector = remember(service) { ImePinyinSyllableSelector(service) }
    return remember(floatingMinY, state.isFloatingMode, effectiveScreenH, state.inputSessionId, state.showKeyboardResize) {
        val floatingDragX = FloatingDragAxis()
        val floatingDragY = FloatingDragAxis()
        KeyboardCallbacks(
            startDeleteDrag = {
                val generation = service.beginDeleteDrag()
                val clearSentence = service.compositionEditHost.sentenceHorizontalDeleteHandler()
                val clearRadical = service.uiState.value.isRadicalLookupMode && service.schemaController.hasRadicalInput()
                val move = when {
                    clearSentence != null -> {
                        var cleared = false
                        val handler: (Int) -> Unit = { distance ->
                            if (!cleared && distance != 0) {
                                cleared = true
                                clearSentence()
                            }
                        }
                        handler
                    }
                    clearRadical -> {
                        var cleared = false
                        val handler: (Int) -> Unit = { distance ->
                            if (!cleared && distance != 0) {
                                cleared = true
                                if (service.schemaController.handleRadicalKey("clear_composition", isShifted = false, hardwareEvent = null)) {
                                    service.composeViewRef?.let { view ->
                                        service.feedbackManager.performKeyPressEffect(keyType = "clear_composition", view = view)
                                    }
                                }
                            }
                        }
                        handler
                    }
                    else -> ImeDistanceBackspace(service, state.inputSessionId)::move
                }
                DeleteDragSession(move) { service.finishDeleteDrag(generation) }
            },
            undo = UndoCallbacks(
                startDeleteHold = {
                    val held = ImeHeldBackspace(service, state.inputSessionId)
                    held.start()
                    DeleteHoldSession(held::finish)
                },
                onUndoForget = { service.keyRouter.undoForgetCandidate() },
                onDismissForgetUndo = { service.keyRouter.dismissForgetUndo() },
                onDismissVoiceNotice = { service.voiceRecognitionHandler.dismissVoiceNotice() },
                onToggleAuxCode = { service.keyRouter.toggleAuxCode() },
            ),
            isDeleteDragging = { service.deleteDragActive.value },
            onLetterNeighbors = { schema, encoded -> service.keyRouter.letterNeighbors = schema to encoded },
            onGlideWord = service.keyRouter::commitGlideWord,
            onGlideCode = service.keyRouter::typeGlideCode,
            onGlideCandidates = service.keyRouter::dispatchChineseGlide,
            onChineseGlideStart = service.keyRouter::prepareChineseGlideStart,
            onT9GlideAlternatives = { digits, words ->
                val state = service.uiState.value
                val added = (digits.length - service.candidateState.value.inputText.count { it.isLetterOrDigit() }).coerceAtLeast(0)
                if (added > 0) service.sessionController.recordTypedLetters(added, fromGlide = true)
                service.candidateTransform.t9GlideAlternatives.offer(digits, words, state.currentSchemaId, state.inputSessionId)
            },
            glidePreviewer = service.keyRouter::glidePreviewer,
            onGlideEnglishPreview = service::showGlideEnglishPreview,
            onGlidePreviewCode = service::showGlidePreviewCode,
            onGlidePreviewEnd = service::endGlidePreview,
            onGlidePreviewHold = service::holdGlidePreview,
            onEnglishGlidePreviewHold = service::holdEnglishGlidePreview,
            onGlidePreviewFinish = service::finishGlidePreview,
            inputAdmissionTicket = {
                (if (service.keyRouter.hasPendingCandidateCommit) null else service.inputReadiness.ticket())
                    ?: null.also { service.noteInputDropped("t9_no_ticket") }
            },
            captureInputContext = service.keyRouter::captureInputContext,
            t9LeftContext = service::t9LeftContext,
            t9GlideComposition = {
                // 九键的 inputText 是回显的拼音，数字要看引擎原始输入；组合已清空时不用上一次的。
                if (service.t9PartialSegments.isNotEmpty() || service.candidateState.value.inputText.isEmpty()) ""
                else T9GlideAlternatives.digitsOf(service.sessionController.engineInput).orEmpty()
            },
            inputCommands = service.inputCommands,
            onT9UnconsumedDelete = service.keyRouter::processDeleteKey,
            onRetryRejectedCommit = service.keyRouter::retryRejectedCommit,
            onCancelRejectedCommit = service.keyRouter::cancelRejectedCommit,
            onOpenPreeditEditor = preeditEditor::open,
            isExternalPreeditKey = { key -> service.keyRouter.schemeCodeKey(key) != null },
            onOpenSentenceEdit = sentenceEditor::open,
            onSentenceCandidates = sentenceEditor::candidates,
            onApplySentenceEdit = sentenceEditor::apply,
            onSentencePreview = sentenceEditor::preview,
            onSentenceHighlightSubToken = sentenceEditor::updateSubHighlight,
            onSentenceDragPreview = sentenceEditor::dragPreview,
            onEndSentencePreview = sentenceEditor::endPreview,
            onPrepareEmptySentenceClear = sentenceEditor::prepareEmptyClear,
            onLivePreeditEdit = preeditEditor::edit,
            onRequestPinyinSyllables = syllableSelector::request,
            onSelectPinyinSyllable = syllableSelector::select,
            onUndoPinyinSyllable = syllableSelector::undo,
            onInputBoxSyllableHighlightChanged = { token -> service.sessionController.updateInputBoxSyllableToken(token) },
            onJapaneseKanaAction = kana@{ action ->
                if (service.inputReadiness.ticket() == null) {
                    service.noteInputDropped("key_not_ready")
                    return@kana
                }
                val input = (action as? com.kingzcheung.xime.ui.keyboard.JapaneseKanaAction.Input)?.romaji
                if (input in listOf(",", ".", "?", "!", "/", "(", ")")) {
                    val punctuation = when (input) { "," -> "、"; "." -> "。"; "/" -> "・"; else -> input!! }
                    service.textCommit.commitLiteralText(punctuation)
                } else {
                    service.schemaController.handleJapaneseKanaAction(action)
                }
            },
            onKeyPress = keyPress@{ key, isShifted ->
                if (service.inputReadiness.ticket() == null) {
                    service.noteInputDropped("key_not_ready")
                    return@keyPress
                }
                val touchShiftMode = service.keyboardViewModel.shiftMode.value
                if (service.keyRouter.usesDirectFieldInput) {
                    service.keyRouter.handleKeyPress(key, isShifted, touchShiftMode = touchShiftMode)
                    return@keyPress
                }
                val preeditKey = if (isShifted && key.length == 1 && key[0] in 'a'..'z') key.uppercase() else key
                if (!service.compositionEditHost.handleKeyInput(preeditKey)) {
                    val numberPanel = service.keyboardViewModel.keyboardState.value is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.Number
                    val separator = key == "'" && service.candidateState.value.isComposing && !service.uiState.value.isAsciiMode
                    // 微软双拼的 ing 在分号上：分号键交给按键队列，打字中送进 Rime 组码，没在打字时照旧按标点上屏（见 ImeKeyRouter）。
                    val semicolonCode = key == ";" && service.keyRouter.semicolonIsCode()
                    // 第三方方案字母表里的符号（声笔的 ; ' , . /）是编码键：交给按键队列送进 Rime（#87）。
                    val schemeCode = if (numberPanel) null else service.keyRouter.schemeCodeKey(key)
                    // 注音键盘的轻声 ˙ 是修饰符号，不能按标点上屏（见 zhuyinKeyIsCode）。
                    val zhuyinKey = !numberPanel && zhuyinKeyIsCode(key, service.uiState.value.isAsciiMode,
                        service.uiState.value.inputProfile)
                    // 笔画键盘的通配符 * 是编码键（代替任意一笔），送进 Rime 引擎而不是当标点直接上屏。
                    val strokeWildcard = !numberPanel && key == "*" && !service.uiState.value.isAsciiMode &&
                        service.uiState.value.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.STROKE
                    if (schemeCode != null) {
                        service.keyRouter.handleKeyPress(schemeCode, false, touchShiftMode = touchShiftMode)
                    } else if (zhuyinKey) {
                        service.keyRouter.handleKeyPress(key, false, touchShiftMode = touchShiftMode)
                    } else if (!numberPanel && !separator && !semicolonCode && !strokeWildcard &&
                        key.isNotEmpty() && key.all { isLiteralPunctuation(it.toString()) }) {
                        service.textCommit.commitLiteralText(key)
                    } else {
                        val activeMergedGroups = com.kingzcheung.xime.rime.MergedLetterInput.activeGroupsFor(
                            service.uiState.value.inputProfile.layout,
                            service.uiState.value.currentSchemaId,
                        )
                        val mergedKey = com.kingzcheung.xime.rime.MergedLetterInput.isGroup(
                            key,
                            !service.uiState.value.isAsciiMode && activeMergedGroups.isNotEmpty(),
                            activeMergedGroups,
                        )
                        service.keyRouter.handleKeyPress(if (mergedKey) key.take(1) else key, isShifted,
                            mergedKey = mergedKey, touchShiftMode = touchShiftMode)
                    }
                }
            },
            onKeyPressDown = { key ->
                com.kingzcheung.xime.stats.TypingStats.onKeyDown(key)
                if (key == "delete") service.predictionManager.cancelForDeletePress()
                else service.predictionManager.invalidatePendingPredictions()
                service.feedbackManager.performKeyPressDownEffect(key, view)
                // 按下就开始算、抬手才显示：反馈先给，再把字母排进引擎先算（只排队，不在主线程算）。
                service.keyRouter.speculateKeyDown(key)
            },
            onKeyRelease = { key ->
                service.feedbackManager.hapticFeedback(view, keyUp = true, type = KeyFeedbackType.fromKey(key))
            },
            onCandidateSelect = { index ->
                service.keyRouter.selectCandidate(index)
            },
            onCandidateSelectWithoutFeedback = { index ->
                service.keyRouter.selectCandidate(index, feedback = false)
            },
            onNextCandidate = service.keyRouter::highlightNextCandidate,
            onPreviousCandidate = service.keyRouter::highlightPreviousCandidate,
            isCandidateSnapshotCurrent = { snapshot -> snapshot.hasSameSelectionSource(service.candidateState.value) },
            onCandidateDelete = { index ->
                service.keyRouter.deleteCandidate(index)
            },
            onAssociationSelect = select@{ index ->
                val candidate = service.candidateState.value
                if (service.uiState.value.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN &&
                    !candidate.isComposing && candidate.inputText.isEmpty() &&
                    (service.inputCommands.hasPendingCommands || service.rimeEngine.compositionActiveForDeletion() != false)) return@select
                service.feedbackManager.performKeyPressEffect(view = view)
                service.keyRouter.selectAssociation(index)
            },
            onFavoriteMatchSelect = { match ->
                service.selectFavoriteMatch(match)
            },
            canForgetAssociation = { word ->
                val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
                val state = service.candidateState.value
                val ui = service.uiState.value
                val englishAssoc = !EmailSuffixes.isSuggestionList(state.associationCandidates) &&
                    !state.isDigitPhraseList && !state.isDeletionRecovery &&
                    (state.pendingEnglishText.isNotEmpty() || ui.isAsciiMode || ui.inputProfile.typesLettersDirectly)
                com.kingzcheung.xime.settings.EnglishWordMemory.contains(rimeDir, word) ||
                    (englishAssoc && com.kingzcheung.xime.settings.EnglishWordMemory.isDemotable(word))
            },
            onAssociationDelete = { word ->
                service.keyRouter.deleteEnglishAssociation(word)
            },
            englishAssociationPinPlaces = { word ->
                service.keyRouter.englishAssociationPinPlaces(word)
            },
            onEnglishAssociationPin = { word, place ->
                service.keyRouter.pinEnglishAssociation(word, place)
            },
            onClearAssociation = {
                service.predictionManager.invalidatePendingPredictions()
                // 清空英文联想候选，并结束英文输入态：pendingEnglish 清空后，
                // 后续刷新不再触发联想异步回填（否则"清了又冒出来"，见
                // ImeSessionController/updateUIWithResult 的在途回填校验）。
                service.candidateState.value = service.candidateState.value.copy(
                    associationCandidates = emptyList(),
                    pendingEnglishText = "",
                    favoriteMatches = emptyList(),
                )
            },
            onToggleDarkMode = { service.toggleDarkMode() },
            onClipboard = {},
            onDismissClipboardPreview = {
                service.candidateState.value.clipboardImage?.let { service.clipboardManager.images.dismissPreview(it.uri) }
                if (service.candidateState.value.isShowingRecentClipboard) {
                    // 关掉过的短信验证码和剪贴板预览标记为已消费，不再在下次弹出键盘或亮屏时反复冒出。
                    if (service.candidateState.value.smsVerificationCode != null) service.clipboardManager.dismissVerificationCode()
                    service.candidateState.value.candidates.forEach { text ->
                        service.clipboardManager.markConsumed(text)
                    }
                    service.recentClipboardItemsState.value.forEach { item ->
                        service.clipboardManager.markConsumed(item.text)
                    }
                    service.candidateState.value = service.candidateState.value.copy(
                        candidates = emptyList(),
                        candidateComments = emptyList(),
                        isShowingRecentClipboard = false,
                        clipboardExtractedCount = 0,
                        clipboardDualItems = false,
                        clipboardImage = null,
                    )
                }
            },
            onClipboardSelect = { text -> service.textCommit.selectClipboardItem(text) },
            onClipboardRecordCommitted = { service.feedbackManager.clipboardCommitFeedback(view) },
            onClipboardImageSelect = { image ->
                service.serviceScope.launch {
                    try {
                        when (service.textCommit.pasteClipboardImage(image)) {
                            false -> service.keyboardViewModel.showOverlay(OverlayRoute.Clipboard(2))
                            null -> android.widget.Toast.makeText(service, "请先选中支持图片的输入框", android.widget.Toast.LENGTH_SHORT).show()
                            true -> {
                                service.clipboardManager.images.clearPasteFailure()
                                if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(service)) {
                                    service.keyboardViewModel.leaveClipboard()
                                }
                            }
                        }
                    } catch (_: Exception) {
                        android.widget.Toast.makeText(service, "图片无法读取，请重新选择（最大 32 MiB）", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onExpandClipboardImages = {
                service.uiState.value = service.uiState.value.copy(clipboardImagesExpanded = true)
                service.keyboardViewModel.showOverlay(OverlayRoute.Clipboard(2))
            },
            onCollapseClipboardImages = {
                service.uiState.value = service.uiState.value.copy(clipboardImagesExpanded = false)
            },
            onClipboardImageSystemPaste = {
                val failure = service.clipboardManager.images.pasteFailure.value
                val editor = service.currentInputEditorInfo
                val connection = service.currentInputConnection
                if (failure != null) {
                    val uri = android.net.Uri.parse(failure.image.uri)
                    if (!editor?.packageName.isNullOrBlank()) {
                        runCatching {
                            service.grantUriPermission(
                                editor!!.packageName,
                                uri,
                                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        }
                    }
                    service.clipboardManager.copyImageUriToSystemClipboard(failure.image)
                }
                service.dismissPredictionsForPaste()
                val pasted = connection != null &&
                    runCatching { connection.performContextMenuAction(android.R.id.paste) }.getOrDefault(false)
                if (pasted) {
                    service.clipboardManager.images.clearPasteFailure()
                    if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(service)) {
                        service.keyboardViewModel.leaveClipboard()
                    }
                } else {
                    android.widget.Toast.makeText(
                        service,
                        "当前输入框不支持自动粘贴图片；图片已复制，请长按输入框粘贴或点击「分享图片」",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onClipboardImageShare = { image, targetPackage ->
                val uri = android.net.Uri.parse(image.uri)
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = image.mimeType
                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    clipData = android.content.ClipData.newUri(service.contentResolver, "图片", uri)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (!targetPackage.isNullOrBlank()) {
                    val targeted = android.content.Intent(send).setPackage(targetPackage)
                    if (targeted.resolveActivity(service.packageManager) != null) send.setPackage(targetPackage)
                }
                runCatching {
                    service.startActivity(android.content.Intent.createChooser(send, "分享图片").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { android.widget.Toast.makeText(service, "没有可接收图片的应用", android.widget.Toast.LENGTH_SHORT).show() }
            },
            onClipboardPullRemote = { service.clipboardSyncBridge?.pullOnce() },
            // 角标、长按、空格两侧标点键和符号面板上屏的符号：
            // 1) 中文拼音/双拼组码期间输入的半角 ' 统一走 Rime 分词（不论内置/外部方案或所在键位，且不被「标点上屏首选」截断）；
            // 2) 第三方方案字母表里的编码键先交给 Rime（#87）；
            // 3) 雾凇 26 键打着 Unicode 码（U26）时角标、长按的数字也接进编码（U2603 → ☃）。
            onCommitText = { text ->
                if (service.inputReadiness.ticket() != null) {
                    val numberPanel = numberPanelShown(service)
                    val pinyinSeparator = !numberPanel &&
                        text == com.kingzcheung.xime.ui.keyboard.SYLLABLE_SEPARATOR &&
                        service.candidateState.value.isComposing &&
                        com.kingzcheung.xime.ui.keyboard.syllableSplitActive(
                            setting = true,
                            ascii = service.uiState.value.isAsciiMode,
                            profile = service.uiState.value.inputProfile,
                        )
                    val schemeCode = if (numberPanel) null else service.keyRouter.schemeCodeKey(text)
                    if (pinyinSeparator) service.keyRouter.handleKeyPress(com.kingzcheung.xime.ui.keyboard.SYLLABLE_SEPARATOR, false)
                    else if (schemeCode != null) service.keyRouter.handleKeyPress(schemeCode, false)
                    else if (!numberPanel && service.keyRouter.unicodeCodeDigit(text)) service.keyRouter.handleKeyPress(text, false)
                    else service.textCommit.commitLiteralText(text)
                }
            },
            onCommitExactText = { text ->
                if (service.inputReadiness.ticket() != null) {
                    val numberPanel = numberPanelShown(service)
                    val pinyinSeparator = !numberPanel &&
                        text == com.kingzcheung.xime.ui.keyboard.SYLLABLE_SEPARATOR &&
                        service.candidateState.value.isComposing &&
                        com.kingzcheung.xime.ui.keyboard.syllableSplitActive(
                            setting = true,
                            ascii = service.uiState.value.isAsciiMode,
                            profile = service.uiState.value.inputProfile,
                        )
                    val schemeCode = if (numberPanel) null else service.keyRouter.schemeCodeKey(text)
                    if (pinyinSeparator) service.keyRouter.handleKeyPress(com.kingzcheung.xime.ui.keyboard.SYLLABLE_SEPARATOR, false)
                    else if (schemeCode != null) service.keyRouter.handleKeyPress(schemeCode, false)
                    else service.textCommit.commitLiteralText(text, preserveWidth = true)
                }
            },
            onDeleteKaomoji = service::deleteKaomojiBeforeCursor,
            onDeleteText = { count -> service.textCommit.deleteClipboardChars(count) },
            onKeyboardResize = resize@{
                val config = service.resources.configuration
                val s = service.uiState.value
                if (s.isFloatingMode && SettingsPreferences.floatingGeometryLocked(service)) {
                    service.keyboardViewModel.closeOverlay()
                    android.widget.Toast.makeText(service, "长按底部小锁 0.5 秒解锁，即可调整尺寸", android.widget.Toast.LENGTH_SHORT).show()
                    return@resize
                }
                val currentSize = service.currentResolvedKeyboardSize ?: service.resolveKeyboardSize(
                    config.screenWidthDp, effectiveScreenH,
                    if (s.isFloatingMode) floatingMinY else s.keyboardBottomPaddingDp + service.keyboardBottomSpaceDp(s), s,
                )
                // The displayed base size excludes expanded clipboard/tool panels and already
                // incorporates automatic defaults; raw height preferences do not describe it.
                val currentHeight = currentSize.height
                val currentWidth = currentSize.width
                // 分体时显示的是贴边占满的宽度，不是存着的非分体宽度：进调节时不拿它当起点，
                // 否则确认（或在调节里关掉分体）会把窄键盘存成整屏宽（11-05 平板）。
                val splitShown = service.splitFullWidthActive(s)
                // 悬浮模式容器本身就是全屏，立刻关闭菜单；固定模式保留菜单直到全屏高度就绪的那一帧，
                // 由 KeyboardView 与 KeyboardResizeOverlay 同帧原子切换（菜单消失 = 遮罩/边框/确认框出现）。
                if (s.isFloatingMode) {
                    service.keyboardViewModel.closeOverlay()
                }
                service.keyboardContainer.updateMatchParentHeight()
                service.resizeOpacityDrafts.clear()
                service.uiState.value = s.copy(
                    showKeyboardResize = true,
                    resizePreviewHeightDp = currentHeight,
                    resizePreviewWidthDp = if (splitShown && s.isFloatingMode) s.floatingWidthDp else currentWidth,
                    fixedWidthDp = if (s.isFloatingMode || splitShown) s.fixedWidthDp else currentWidth,
                    resizeInitialFloating = s.isFloatingMode,
                    resizeInitialSplit = SettingsPreferences.isSplitKeyboardEnabled(service),
                    resizeInitialX = s.floatingOffsetX,
                    resizeInitialY = s.floatingOffsetY,
                )
            },
            onReloadConfig = { service.schemaController.reloadConfig() },
            onSettings = { service.schemaController.openSettings() },
            onSettingsPage = { service.schemaController.openSettings(it) },
            onSwitchSchema = { schemaId -> if (service.inputReadiness.ticket() != null) service.schemaController.switchSchema(schemaId) },
            onSwitchSchemaForLayout = { schemaId ->
                if (service.inputReadiness.ticket() != null) service.schemaController.switchSchema(schemaId, stayInHandwriting = false)
            },
            onHandwritingExpand = { expanded ->
                com.kingzcheung.xime.ui.keyboard.HandwritingFullscreenMemory.write(service, expanded)
                service.uiState.value = service.uiState.value.copy(handwritingExpanded = expanded, handwritingRestored = false)
            },
            onHandwritingToggle = { service.schemaController.toggleHandwriting() },
            onRadicalLookupToggle = { service.schemaController.toggleRadicalLookup() },
            onToggleSchemaSwitch = { sw -> service.sessionController.toggleSchemaSwitch(sw) },
            onHideKeyboard = { service.hideKeyboard() },
            onSwitchKeyboard = {
                val imm = service.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                @Suppress("DEPRECATION")
                imm.showInputMethodPicker()
            },
            onSwitchSystemIme = { imeId -> service.switchToSystemInputMethod(imeId) },
            onOpenSystemImeSettings = { service.openSystemInputMethodSettings() },
            onBottomLiftDragSelectHaptic = { service.feedbackManager.hapticFeedback(view, longPress = true) },
            onToolbarEditingAction = { action -> service.schemaController.handleToolbarEditingAction(action) },
            onCommitImage = { imagePath ->
                val success = service.textCommit.commitImage(imagePath)
                if (!success) {
                    android.widget.Toast.makeText(
                        service,
                        "发送失败，已复制到剪贴板",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    service.clipboardManager.copyImageToSystemClipboard(imagePath)
                }
            },
            onVoiceModeChange = { enabled ->
                if (!enabled) {
                    // 长按抬手：结束语音会话（提交当前已识别文本并停止识别）
                    service.endVoiceSession()
                } else if (!service.uiState.value.isVoiceMode && service.ensureVoiceInputReady()) {
                    service.runAfterCommittingFirstCandidate {
                        if (service.uiState.value.isVoiceMode || service.editorInputPolicy.field.blocksVoice ||
                            !com.kingzcheung.xime.util.PermissionHelper.hasRecordAudioPermission(service)
                        ) return@runAfterCommittingFirstCandidate
                        TerminalEditor.voiceActive = true
                        service.uiState.value = service.uiState.value.copy(
                            isVoiceMode = true,
                            voiceSticky = false,
                            voiceButtonState = VoiceButtonState(bottomActive = true),
                            voiceRecognizedText = ""
                        )
                        service.keyboardViewModel.enterVoice()
                        service.feedbackManager.performVibration()
                        service.isTrackingVoiceButtons = true
                        service.keyboardContainer.enableVoiceButtonTracking()
                        service.voiceRecordingStarted = true
                        // 立即提前启动麦克风录音（等 150ms 的话模型常驻时加载极快，
                        // preStarted 可能还没创建好就被 startRecording 跳过，导致开头丢失）
                        service.voiceRecognitionHandler.startDelayedPreStart(0)
                        service.voiceRecognitionHandler.startRecognition()
                    }
                }
            },
            onVoiceStickyToggle = {
                val state = service.uiState.value
                if (state.isVoiceMode && state.voiceSticky) {
                    // 再次点击麦克风：停止录音并提交转录。
                    service.endVoiceSession()
                } else if (!state.isVoiceMode && service.ensureVoiceInputReady()) {
                    // 工具栏独立语音组件，不占用空格或改变键盘页面。
                    service.runAfterCommittingFirstCandidate {
                        if (service.uiState.value.isVoiceMode || service.editorInputPolicy.field.blocksVoice ||
                            !com.kingzcheung.xime.util.PermissionHelper.hasRecordAudioPermission(service)
                        ) return@runAfterCommittingFirstCandidate
                        service.resetVoiceContinuousSessionOverride()
                        service.beginVoiceSessionTracking()
                        service.feedbackManager.playKeySound("voice_start")
                        TerminalEditor.voiceActive = true
                        service.uiState.value = service.uiState.value.copy(
                            isVoiceMode = true,
                            voiceSticky = true,
                            voiceButtonState = VoiceButtonState(bottomActive = true),
                            voiceRecognizedText = ""
                        )
                        service.voiceRecordingStarted = true
                        service.voiceRecognitionHandler.startDelayedPreStart(0)
                        service.voiceRecognitionHandler.startRecognition()
                    }
                }
            },
            onVoiceHoldStart = {
                val state = service.uiState.value
                if (!state.isVoiceMode && service.ensureVoiceInputReady(showBlockedToast = true)) {
                    service.runAfterCommittingFirstCandidate {
                        if (service.uiState.value.isVoiceMode || service.editorInputPolicy.field.blocksVoice ||
                            !com.kingzcheung.xime.util.PermissionHelper.hasRecordAudioPermission(service)
                        ) return@runAfterCommittingFirstCandidate
                        service.beginSpaceVoiceHold()
                        service.beginVoiceSessionTracking()
                        service.feedbackManager.playKeySound("voice_start")
                        service.feedbackManager.hapticFeedback(view, longPress = true)
                        TerminalEditor.voiceActive = true
                        service.uiState.value = service.uiState.value.copy(
                            isVoiceMode = true,
                            voiceSticky = true,
                            voiceButtonState = VoiceButtonState(bottomActive = true),
                            voiceRecognizedText = ""
                        )
                        service.voiceRecordingStarted = true
                        service.voiceRecognitionHandler.startDelayedPreStart(0)
                        service.voiceRecognitionHandler.startRecognition()
                    }
                }
            },
            onVoiceHoldEnd = {
                // 按住空格说话松手：结束并上屏。只收尾工具栏同一条语音路径，没开起来（输入框不许语音等）时不开麦。
                val state = service.uiState.value
                if (state.isVoiceMode && state.voiceSticky) service.endVoiceSession()
            },
            onVoiceHoldEndAutoSend = { autoSend ->
                val state = service.uiState.value
                if (state.isVoiceMode && state.voiceSticky) service.endVoiceSession(autoSend = autoSend)
            },
            onVoiceHoldCancel = {
                // 按住空格说话上滑后松手：停麦，这次说的字撤掉，不上屏。
                val state = service.uiState.value
                if (state.isVoiceMode && state.voiceSticky) service.cancelVoiceSession()
            },
            onVoiceNormalLock = {
                service.disableVoiceContinuousForSession()
            },
            onVoiceContinuousLock = {
                service.enableTemporaryVoiceContinuous()
            },
            onFloatingVoicePadChange = { enabled ->
                service.setFloatingVoicePadMode(enabled)
            },
            onFloatingVoicePadContinuousToggle = {
                val state = service.uiState.value
                if (state.isVoiceMode && state.voiceSticky) {
                    service.endVoiceSession()
                } else if (!state.isVoiceMode && service.ensureVoiceInputReady()) {
                    service.runAfterCommittingFirstCandidate {
                        if (service.uiState.value.isVoiceMode || service.editorInputPolicy.field.blocksVoice ||
                            !com.kingzcheung.xime.util.PermissionHelper.hasRecordAudioPermission(service)
                        ) return@runAfterCommittingFirstCandidate
                        service.enableTemporaryVoiceContinuous()
                        service.beginVoiceSessionTracking()
                        service.feedbackManager.playKeySound("voice_start")
                        TerminalEditor.voiceActive = true
                        service.uiState.value = service.uiState.value.copy(
                            isVoiceMode = true,
                            voiceSticky = true,
                            voiceButtonState = VoiceButtonState(bottomActive = true),
                            voiceRecognizedText = ""
                        )
                        service.voiceRecordingStarted = true
                        service.voiceRecognitionHandler.startDelayedPreStart(0)
                        service.voiceRecognitionHandler.startRecognition()
                    }
                }
            },
            onFloatingVoicePadTouchRegionsChanged = { rects ->
                service.updateFloatingVoicePadTouchRegions(rects)
            },
            onPageDown = { service.keyRouter.pageDown() },
            onPageUp = { service.keyRouter.pageUp() },
            onGlobalCandidateSelect = { globalIndex ->
                service.keyRouter.selectCandidateGlobal(globalIndex)
            },
            onGlobalCandidateSelectWithoutFeedback = { globalIndex ->
                service.keyRouter.selectCandidateGlobal(globalIndex, feedback = false)
            },
            onGlobalCandidateDelete = { globalIndex ->
                service.keyRouter.deleteCandidateGlobal(globalIndex)
            },
            candidatePinState = { text -> service.rimeEngine.candidatePinState(text) },
            onCandidatePin = { text, pinned -> service.keyRouter.pinCandidate(text, pinned) },
            candidatePinPlaces = { text ->
                service.rimeEngine.candidatePinInfo(text)?.let { info ->
                    intArrayOf(if (info.pinned) info.pinnedPlace else -1, info.menuPlace)
                }
            },
            onCandidatePinAt = { text, place -> service.keyRouter.pinCandidateAt(text, place) },
            onRequestExpandedCandidates = {
                // Expanded candidates have global indices; leave the collapsed page's focus behind.
                service.candidateState.value = service.candidateState.value.copy(candidateFocus = null)
                service.refreshExpandedCandidates()
            },
            onExtendCandidateStrip = { service.extendCandidateStrip() },
            onSingleCharFilterOn = { service.loadSingleCharacterCandidates() },
            onSyncCompositionEditHost = service.compositionEditHost::attach,
            onCursorMove = { direction ->
                if (service.compositionEditHost.handleCursorMove("preedit_cursor:$direction")) {
                    service.feedbackManager.cursorStepFeedback(view)
                } else service.schemaController.moveEditorCursor(direction, spaceCursorSelecting(service)) {
                    service.feedbackManager.cursorStepFeedback(view)
                }
            },
            onCursorMoveVertical = { steps ->
                val edge = if (steps < 0) "start" else "end"
                if (!service.compositionEditHost.handleCursorMove("preedit_cursor:$edge"))
                    service.schemaController.moveEditorCursorVertical(steps, spaceCursorSelecting(service)) {
                        service.feedbackManager.cursorStepFeedback(view)
                    }
            },
            onGestureAction = { action, value ->
                action.execute(service, value)
            },
            onUpdateQuickActions = { layout ->
                SettingsPreferences.setQuickActions(service, layout)
                service.uiState.value = service.uiState.value.copy(
                    toolbarButtons = layout.toolbar, menuButtons = layout.menu)
            },
            onOpenToolPanel = { pluginId -> service.openToolPanel(pluginId) },
            onToolPanelClose = { service.closeToolPanel() },
            onToolPanelItemClick = { item -> service.commitToolPanelItem(item) },
            onToolPanelAction = { actionId -> service.dispatchToolPanelAction(actionId) },
            onToolPanelQuickOptions = { pluginId -> service.toolPanelQuickOptions(pluginId) },
            onToolPanelQuickSelect = { pluginId, key, option -> service.toolPanelQuickSelect(pluginId, key, option) },
            onToolPanelTextChange = { text -> service.liveToolBar.onTextChanged(text) },
            onClipboardSearchOpen = { service.openClipboardSearch() },
            onClipboardTranslate = { text -> service.translateClipboardText(text) },
            clipboardTranslateAvailable = { service.clipboardTranslatePluginId() != null },
            onClipboardSearchClose = { service.closeClipboardSearch(openBoard = true) },
            onClipboardSearchSplit = { text ->
                service.openSplitFromClipboardSearch(text)
            },
            onClipboardSearchSubmit = { service.submitClipboardSearch() },
            onClipboardSearchSelect = { text -> service.selectClipboardSearchResult(text) },
            onClipboardSearchImageSelect = { image ->
                service.feedbackManager.clipboardCommitFeedback(view)
                // Leave search first: an image never goes into the search field.
                service.closeClipboardSearch(openBoard = false)
                service.keyboardCallbacks?.onClipboardImageSelect?.invoke(image)
            },
            onToolPanelFocusChange = { focused ->
                val ui = service.uiState.value
                if (ui.toolPanelVisible && ui.toolPanelDisplay == com.kingzcheung.xime.plugin.core.api.ToolResult.LIVE.name) {
                    // 翻译栏：点栏进栏；离开只在用户点了应用输入框时（见 setLiveBarFocus）。
                    if (focused) service.setLiveBarFocus(true)
                } else {
                    service.uiState.value = ui.copy(toolPanelInputFocused = ui.toolPanelFocusAfter(focused))
                    service.syncInputTargetGeneration()
                }
            },
            onKeyboardModeChange = { chineseMode ->
                if (service.isChineseMode != chineseMode) {
                    service.isChineseMode = chineseMode
                    if (!chineseMode) {
                        service.candidateState.value = service.candidateState.value.copy(
                            associationCandidates = emptyList(),
                            favoriteMatches = emptyList(),
                        )
                    }
                }
            },
            onDismissDeploying = { service.hideKeyboard() },
            onFloatingModeChange = { enabled -> service.schemaController.toggleFloatingMode(enabled, floatingMinY, persist = !service.uiState.value.showKeyboardResize) },
            onFloatingKeyboardDrag = { dx, dy ->
                val s = service.uiState.value
                val density = service.resources.displayMetrics.density
                val screenW = (service.keyboardContainer.width / density).roundToInt().takeIf { it > 0 }
                    ?: service.resources.configuration.screenWidthDp
                val screenH = (service.keyboardContainer.height / density).roundToInt().takeIf { it > 0 }
                    ?: effectiveScreenH
                val cardWidth = service.currentFloatingCardWidthDp.takeIf { it > 0 }
                    ?: s.floatingWidthDp.takeIf { it > 0 } ?: screenW
                val halfMargin = ((screenW - cardWidth) / 2f).roundToInt().coerceAtLeast(0)
                val actualCardH = if (service.currentFloatingCardHeightDp > 0) service.currentFloatingCardHeightDp else service.currentEffectiveKeyboardHeight
                // 转着的卡片与界面用同一套旋转限位：顶部条和拖动按钮在屏内，底角可以略出屏。
                val rotated = com.kingzcheung.xime.ui.keyboard.floatingRotatedOffsetBounds(screenW.toFloat(), screenH.toFloat(),
                    cardWidth.toFloat(), actualCardH.toFloat(), s.floatingRotation, floatingMinY.toFloat())
                    .takeIf { com.kingzcheung.xime.ui.keyboard.isFloatingRotated(s.floatingRotation) && it.feasible }
                val maxOffsetY = (screenH - actualCardH).coerceAtLeast(floatingMinY)
                val newX = if (rotated != null) rotated.clampX(s.floatingOffsetX + dx).roundToInt()
                    else floatingDragX.move(s.floatingOffsetX.coerceIn(-halfMargin, halfMargin), dx, -halfMargin, halfMargin)
                val newY = if (rotated != null) rotated.clampY(s.floatingOffsetY + dy).roundToInt()
                    else floatingDragY.move(s.floatingOffsetY.coerceIn(floatingMinY, maxOffsetY), dy, floatingMinY, maxOffsetY)
                service.uiState.value = s.copy(
                    floatingOffsetX = newX,
                    floatingOffsetY = newY,
                )
            },
            onFloatingKeyboardRotate = { degrees ->
                val s = service.uiState.value
                val angle = degrees.coerceIn(-90f, 90f)
                service.uiState.value = s.copy(floatingRotation = angle)
                // 只在调节界面点确认时调用，直接保存。
                val isLandscape = service.isScreenLandscape()
                SettingsPreferences.setFloatingRotation(service, angle, isLandscape)
                // 卡片矩形可能没变，触摸区却要按新角度重算。
                service.keyboardContainer.requestLayout()
            },
            onFloatingKeyboardResize = { widthDp, heightDp, offsetXDp, bottomOffsetDp ->
                // 拖亮着的角标松手：和调节界面确认悬浮尺寸同样保存（高度按悬浮高度范围存，宽度和位置按横竖屏存）。
                // 分体两半贴边占满宽度，不覆盖非分体时的宽度和水平位置。
                val s = service.uiState.value
                val isLandscape = service.isScreenLandscape()
                val split = service.splitKeyboardActive(s)
                val savedHeight = KeyboardHeightProfiles.save(service, true, isLandscape, heightDp, effectiveScreenH)
                val width = if (split) s.floatingWidthDp else widthDp
                val offsetX = if (split) s.floatingOffsetX else offsetXDp
                if (!split) {
                    SettingsPreferences.setFloatingWidthDp(service, width, isLandscape)
                    SettingsPreferences.setFloatingOffsetX(service, offsetX, isLandscape)
                }
                SettingsPreferences.setFloatingOffsetY(service, bottomOffsetDp, isLandscape)
                service.uiState.value = service.uiState.value.copy(
                    keyboardHeightDp = savedHeight,
                    floatingWidthDp = width,
                    floatingOffsetX = offsetX,
                    floatingOffsetY = bottomOffsetDp,
                )
                service.refreshKeyboardGeometry()
            },
            onFloatingKeyboardDragEnd = {
                floatingDragX.reset()
                floatingDragY.reset()
                val s = service.uiState.value
                val isLandscape = service.isScreenLandscape()
                if (!s.showKeyboardResize) {
                    SettingsPreferences.setFloatingOffsetX(service, s.floatingOffsetX, isLandscape)
                    SettingsPreferences.setFloatingOffsetY(service, s.floatingOffsetY, isLandscape)
                }
            },
            onT9ReplaceFullPinyin = { pinyin ->
                service.serviceScope.launch(service.keyProcessingDispatcher) {
                    when {
                        pinyin == T9InputController.CLEAR_COMPOSITION_ONLY -> {
                            service.rimeEngine.clearComposition()
                        }
                        pinyin == T9InputController.CLEAR_ALL -> {
                            service.t9PartialSegments.clear()
                            service.rimeEngine.endQueuedComposition(t9 = true)
                        }
                        pinyin.isEmpty() -> {
                            service.rimeEngine.clearComposition()
                        }
                        else -> {
                            service.rimeEngine.setInput(pinyin)
                        }
                    }
                    val composition = service.rimeEngine.getComposition()
                    withContext(Dispatchers.Main) {
                        service.mainHandler.post { service.sessionController.applyComposition(composition) }
                    }
                }
            },
            onT9RightCommitUndone = service::handleT9RightCommitUndone,
            onT9RefreshComposition = { composition, injections ->
                // composition 由 T9 控制器在 flush 后一次取回并传入，
                // 避免在此再次 getComposition 造成重复 JNI 往返。
                // 控制器已在 Main 执行并校验刷新代际；二次 post 会让旧快照越过 literal 复位。
                service.sessionController.applyComposition(composition, emptyList(), injections)
            },
            onTCandidateTransform = { result ->
                // T9 后台线程（t9Dispatcher）调用：同步等插件至多 15ms，主线程零等待
                service.candidateTransform.transformForT9(result)
            },
            onT9SwitchAway = {
                service.keyRouter.postRimeJob {
                    service.sessionController.commitFirstCandidateAndClearT9()
                }
            },
            onCommitCandidateBeforeModeChange = {
                service.keyRouter.postRimeJob {
                    service.textCommit.commitCompositionAndLiteral()
                }
            },
            onCommitTypedBeforeModeChange = {
                service.keyRouter.postRimeJob {
                    service.textCommit.commitCompositionAndLiteral(asTyped = true)
                }
            },
            onShowQuickSendForm = {
                // 从 Overlay 页面（剪贴板面板）打开表单时必须退出 Overlay：
                // Overlay 渲染为全屏 clickable Box（吞点击），若不退出，表单会被
                // 盖在其下——可见但关闭按钮等点击全部失效（openQuickSend 统一处理）。
                // The floating editor reuses IME input without adding height to the keyboard.
                service.openQuickSend(kind = QuickSendDraftKind.CLIPBOARD_ADD, returnToFavorites = false)
            },
            onShowFavoriteAddForm = { returnToFavorites ->
                service.openQuickSend(kind = QuickSendDraftKind.FAVORITE_ADD, returnToFavorites = returnToFavorites)
            },
            // 同 onShowQuickSendForm：编辑入口在剪贴板面板内，先退出 Overlay 防表单被盖
            onQuickSendEditItem = { id, text, code ->
                service.openQuickSend(
                    itemId = id,
                    text = text,
                    code = code,
                    kind = QuickSendDraftKind.CLIPBOARD_EDIT,
                    returnToFavorites = false,
                )
            },
            onReviewOcrText = { text ->
                service.openQuickSend(
                    text = text,
                    kind = QuickSendDraftKind.OCR_REVIEW,
                    returnToFavorites = false,
                )
            },
            onRetakeOcr = {
                com.kingzcheung.xime.ocr.OcrGallerySelection.uri.value = null
                service.closeQuickSend()
                service.keyboardViewModel.showOverlay(OverlayRoute.Ocr)
            },
            onEditFavoriteTextItem = { id, text, code, title ->
                service.openQuickSend(
                    itemId = id,
                    text = text,
                    code = code,
                    title = title,
                    kind = QuickSendDraftKind.FAVORITE_EDIT,
                    returnToFavorites = true,
                )
            },
            canEditEnglishWord = { word ->
                com.kingzcheung.xime.settings.EnglishWordMemory.isEditableCandidate(word) &&
                    (supportsEnglishMemoryRecallSchema(service.uiState.value.currentSchemaId) ||
                        service.uiState.value.inputProfile.typesLettersDirectly)
            },
            onEditEnglishMemoryWord = { word -> service.openEnglishMemoryEdit(word) },
            onSaveEnglishMemoryWord = { oldWord, newWord ->
                val res = com.kingzcheung.xime.settings.EnglishWordMemory.rename(
                    com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service),
                    oldWord,
                    newWord,
                    allowCreate = true,
                )
                if (res == com.kingzcheung.xime.settings.EnglishWordMemory.RenameResult.SAVED) {
                    service.keyRouter.onEnglishMemoryUpdated()
                }
                res
            },
            onHideQuickSendForm = {
                android.util.Log.d("QuickSendForm", "onHideQuickSendForm invoked")
                val current = service.uiState.value
                val wasEnglishWord = current.quickSendEditingEnglishWord != null
                val wasOcrReview = current.quickSendDraftKind == QuickSendDraftKind.OCR_REVIEW
                val returnToFavorites = current.quickSendReturnToFavorites
                service.closeQuickSend()
                if (wasOcrReview) {
                    com.kingzcheung.xime.ocr.DocumentOcrActivity.finishHost()
                } else if (!wasEnglishWord) {
                    service.keyboardViewModel.showOverlay(OverlayRoute.Clipboard(0, favorites = returnToFavorites))
                }
            },
            // 关闭表单时由 closeQuickSend 统一还原回车键。
            onQuickSendFormFocusChange = { focused: Boolean ->
                service.uiState.value = QuickSendTransitions.textFocus(service.uiState.value, focused)
                service.syncInputTargetGeneration()
            },
            onQuickSendCodeFocusChange = { focused: Boolean ->
                service.uiState.value = QuickSendTransitions.codeFocus(service.uiState.value, focused)
                service.syncInputTargetGeneration()
            },
            onQuickSendTitleFocusChange = { focused: Boolean ->
                service.uiState.value = QuickSendTransitions.titleFocus(service.uiState.value, focused)
                service.syncInputTargetGeneration()
            },
        )
    }
}

/** 空格移光标时按 Shift 扩选（或底部留白长按 1 秒拖选）；长按拖选不消耗 Shift。 */
private fun spaceCursorSelecting(service: XimeInputMethodService): Boolean {
    if (com.kingzcheung.xime.ui.keyboard.SpaceCursorShift.isHoldSelecting) return true
    return com.kingzcheung.xime.ui.keyboard.SpaceCursorShift.selecting(service.keyboardViewModel.shiftMode.value).also {
        if (it) service.keyboardViewModel.onCharacterTyped()
    }
}

/** 数字面板上的 . / 是数字和运算符，不当方案编码键（#87）。 */
private fun numberPanelShown(service: XimeInputMethodService): Boolean =
    service.keyboardViewModel.keyboardState.value is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.Number
