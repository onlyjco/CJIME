package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.GestureAction
import com.kingzcheung.xime.rime.RimeComposition
import com.kingzcheung.xime.rime.RimeProcessResult
import com.kingzcheung.xime.viewmodel.SchemaSwitchUiState

data class KeyboardCallbacks(
    val onKeyPress: (String, Boolean) -> Unit,
    val onLetterNeighbors: ((String, String) -> Unit)? = null,
    /**
     * 英文滑行：识别出的候选（去撇号的小写写法和轨迹代价）与按 Shift 改大小写的规则；
     * 输入法按上下文（连着划时连同上一个词）选出上屏的词，其余作为可替换的英文候选。
     */
    val onGlideWord: ((List<com.kingzcheung.xime.glide.GlideCandidate>, (String) -> String) -> Unit)? = null,
    /** 中文滑行：识别出的一个词的编码（全拼或双拼），按点按同一路径接进当前编码；其后几个编码作候选栏里的备选。 */
    val onGlideCode: ((String, List<String>, Long?) -> Unit)? = null,
    /** 中文连续整句滑行（本地个人自递进模式）：传递多候选路径与轨迹，由后端联合语言模型重排并自校准。 */
    val onGlideCandidates: ((com.kingzcheung.xime.glide.ChineseGlideDispatch) -> Unit)? = null,
    /** 中文 26 键/双拼滑行刚被接管（手指开始滑出）时触发，用于「连滑自动上屏前词」提前提交上一笔候选。 */
    val onChineseGlideStart: (() -> Unit)? = null,
    /** 九键滑行：这一笔要打入的数字串和同一笔的备选词，在打入之前登记；候选栏在首选之后给出（#214）。 */
    val onT9GlideAlternatives: ((String, List<String>) -> Unit)? = null,
    /** 英文滑行实时预览：每笔开头取一次，返回按上下文算“现在抬手会上屏什么”的函数（可在后台线程调用）。 */
    val glidePreviewer: (() -> ((List<com.kingzcheung.xime.glide.GlideCandidate>, (String) -> String) -> GlideEnglishPreview)?)? = null,
    val onGlideEnglishPreview: ((GlideEnglishPreview, Long) -> Unit)? = null,
    val onGlidePreviewCode: ((String, Long, Int) -> Unit)? = null,
    val onGlidePreviewEnd: (() -> Unit)? = null,
    val onGlidePreviewHold: (() -> Long?)? = null,
    val onEnglishGlidePreviewHold: (() -> Long?)? = null,
    val onGlidePreviewFinish: ((Long, Boolean) -> Unit)? = null,
    val inputAdmissionTicket: () -> Long? = { 0L },
    val captureInputContext: () -> kotlin.coroutines.CoroutineContext = { kotlin.coroutines.EmptyCoroutineContext },
    /** 九键组句和中文滑行选编码的上文：组合为空时光标前的已上屏文字；null 表示未知或正在组合。 */
    val t9LeftContext: () -> String? = { null },
    /**
     * 九键滑行抬手时组合里已有的数字（先打 hua 再划 xing 时是 482）；分段上屏过一部分、不是纯数字、没在打字时为空。
     * 同一条线上的编码按它挑（[com.kingzcheung.xime.glide.T9Glide.preferJoint]）。
     */
    val t9GlideComposition: () -> String = { "" },
    val inputCommands: com.kingzcheung.xime.rime.InputCommandQueue? = null,
    val onT9UnconsumedDelete: (suspend (com.kingzcheung.xime.keyboard.RepeatInput?) -> Unit)? = null,
    val onKeyPressDown: ((String) -> Unit)? = null,
    val onKeyRelease: ((String) -> Unit)? = null,
    val onCandidateSelect: (Int) -> Unit,
    val onCandidateSelectWithoutFeedback: ((Int) -> Unit)? = null,
    val onGlobalCandidateSelectWithoutFeedback: ((Int) -> Unit)? = null,
    val onNextCandidate: (com.kingzcheung.xime.service.CandidateState) -> Unit = {},
    val onPreviousCandidate: (com.kingzcheung.xime.service.CandidateState) -> Unit = {},
    val onRetryRejectedCommit: () -> Unit = {},
    val onCancelRejectedCommit: () -> Unit = {},
    /** Validate the rendered list again when a tap or delayed deletion is delivered. */
    val isCandidateSnapshotCurrent: (com.kingzcheung.xime.service.CandidateState) -> Boolean = { true },
    val onOpenPreeditEditor: ((Int?, (com.kingzcheung.xime.rime.PinyinEditSession?) -> Unit) -> Unit)? = null,
    val onOpenSentenceEdit: ((Int, Int, Long, (com.kingzcheung.xime.service.SentenceEditSession?) -> Unit) -> Unit)? = null,
    val onSentenceCandidates: ((com.kingzcheung.xime.service.SentenceEditSession, String, List<com.kingzcheung.xime.rime.PinyinSyllableOption>, String, (com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidates) -> Unit) -> Unit)? = null,
    val onApplySentenceEdit: ((com.kingzcheung.xime.service.SentenceEditSession, List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>, Boolean, (Boolean) -> Unit) -> Unit)? = null,
    val onSentencePreview: ((com.kingzcheung.xime.service.SentenceEditSession, String, List<IntRange>) -> Unit)? = null,
    val onSentenceHighlightSubToken: ((com.kingzcheung.xime.service.SentenceEditSession, Pair<Int, Boolean>?) -> Unit)? = null,
    val onSentenceDragPreview: ((com.kingzcheung.xime.service.SentenceEditSession?) -> Unit)? = null,
    val onEndSentencePreview: ((com.kingzcheung.xime.service.SentenceEditSession, Boolean) -> Unit)? = null,
    val onPrepareEmptySentenceClear: ((com.kingzcheung.xime.service.SentenceEditSession, (Boolean) -> Unit) -> Unit)? = null,
    /** Installed by the visible editor; the IME service consumes Back before hiding. */
    var onDismissPreeditEditor: (() -> Unit)? = null,
    /**
     * 用户主动关闭拼音编辑条（点 ×、返回键）：先将光标归回编码末尾再关，
     * 避免关闭后视觉或引擎光标停留在编码中间导致后续输入位置错乱。
     */
    var onExitPreeditEditor: (() -> Unit)? = null,
    var onPreeditKeyInput: ((String) -> Boolean)? = null,
    val isExternalPreeditKey: ((String) -> Boolean)? = null,
    var onSentenceGlideCode: ((String) -> Boolean)? = null,
    var onSentenceHorizontalDelete: (() -> Unit)? = null,
    /** 笔画筛选激活时，输入符号前先把笔画筛选后的第一候选入队上屏并清掉笔画码；返回 true 表示已入队选词。 */
    var onCommitFirstStrokeCandidateForSymbol: (() -> Boolean)? = null,
    /** Touch cursor gestures can enter preedit editing; physical arrows never call this. */
    var onPreeditCursorMove: ((String) -> Boolean)? = null,
    /** Sync active overlay-edit handlers into Service's session-guarded CompositionEditHost (null on dispose). */
    val onSyncCompositionEditHost: ((com.kingzcheung.xime.service.CompositionEditHost.Registration?) -> Unit)? = null,
    val onLivePreeditEdit: ((com.kingzcheung.xime.rime.PinyinEditSession, String?, Int?, String?, (com.kingzcheung.xime.rime.PinyinEditSession?) -> Unit) -> Unit)? = null,
    // 长按候选删除自造词：index 为候选栏显示索引（候选栏→服务层透传）
    val onCandidateDelete: ((Int) -> Unit)? = null,
    /**
     * 候选展开页点选（本地分页）：globalIndex 为跨页全量候选列表中的索引，
     * 服务层走 select_candidate 全局索引（区别于候选栏的当前页内索引）。
     */
    val onGlobalCandidateSelect: ((Int) -> Unit)? = null,
    /** 候选展开页长按删除自造词：globalIndex 为跨页全量候选列表中的索引。 */
    val onGlobalCandidateDelete: ((Int) -> Unit)? = null,
    /** 长按卡片的「固定」：这个词在当前编码下是否已固定；null＝不能固定（不显示按钮）。 */
    val candidatePinState: (String) -> Boolean? = { null },
    /** 固定（true）或取消固定（false）当前编码下的这个词。 */
    val onCandidatePin: ((String, Boolean) -> Unit)? = null,
    /**
     * 长按卡片的位置：[固定在第几位（-1 没固定、0 排第一、N 第 N 位）, 现在排第几（0 没找到）]；
     * null＝不能固定。
     */
    val candidatePinPlaces: (String) -> IntArray? = { null },
    /** 固定在第 N 位：当前编码下这个词锁在这个位置，没固定的词照常学习。 */
    val onCandidatePinAt: ((String, Int) -> Unit)? = null,
    /** 用户展开候选页时请求服务层拉取跨页全量候选（本地分页数据源）。 */
    val onRequestExpandedCandidates: (() -> Unit)? = null,
    /** 收起的候选栏滑到最后几个：服务层把展开列表接到候选栏后面。 */
    val onExtendCandidateStrip: (() -> Unit)? = null,
    /** 展开页打开了「单字」：服务层在已读候选里单字不够时接着往后读。 */
    val onSingleCharFilterOn: (() -> Unit)? = null,
    val onRequestPinyinSyllables: ((Long, (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit) -> Unit)? = null,
    val onSelectPinyinSyllable: ((com.kingzcheung.xime.rime.PinyinSyllableChoices, Int,
        (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit) -> Unit)? = null,
    /** Takes back the last chosen syllable; the second lambda runs when nothing was taken back. */
    val onUndoPinyinSyllable: ((com.kingzcheung.xime.rime.PinyinSyllableChoices, () -> Unit,
        (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit) -> Unit)? = null,
    val onInputBoxSyllableHighlightChanged: ((Int?) -> Unit)? = null,
    val onAssociationSelect: ((Int) -> Unit)? = null,
    val onFavoriteMatchSelect: ((com.kingzcheung.xime.clipboard.FavoriteTriggerMatch) -> Unit)? = null,
    val canForgetAssociation: ((String) -> Boolean)? = null,
    val onAssociationDelete: ((String) -> Unit)? = null,
    val englishAssociationPinPlaces: ((String) -> IntArray?) = { null },
    val onEnglishAssociationPin: ((String, Int?) -> Unit)? = null,
    val onClearAssociation: (() -> Unit)? = null,
    val onToggleDarkMode: (() -> Unit)? = null,
    val onClipboard: (() -> Unit)? = null,
    val onDismissClipboardPreview: (() -> Unit)? = null,
    val onClipboardSelect: ((String) -> Unit)? = null,
    /** A clipboard record (text or picture) was put into the text from the clipboard board. */
    val onClipboardRecordCommitted: (() -> Unit)? = null,
    val onClipboardImageSelect: ((com.kingzcheung.xime.clipboard.ClipboardImage) -> Unit)? = null,
    val onClipboardImageShare: ((com.kingzcheung.xime.clipboard.ClipboardImage, String?) -> Unit)? = null,
    val onClipboardImageSystemPaste: (() -> Unit)? = null,
    val onExpandClipboardImages: (() -> Unit)? = null,
    val onCollapseClipboardImages: (() -> Unit)? = null,
    val onCommitText: ((String) -> Unit)? = null,
    val onDeleteText: ((Int) -> Unit)? = null,
    val onKeyboardResize: (() -> Unit)? = null,
    val onReloadConfig: (() -> Unit)? = null,
    val onSettings: (() -> Unit)? = null,
    val onSettingsPage: ((String) -> Unit)? = null,
    val onSwitchSchema: ((String) -> Unit)? = null,
    /** 在「布局」一排点了布局：和 [onSwitchSchema] 一样换方案，但开着手写时回到键盘，不再重开手写。 */
    val onSwitchSchemaForLayout: ((String) -> Unit)? = null,
    val onHandwritingExpand: ((Boolean) -> Unit)? = null,
    val onHandwritingToggle: (() -> Unit)? = null,
    val onRadicalLookupToggle: (() -> Unit)? = null,
    val onToggleSchemaSwitch: ((SchemaSwitchUiState) -> Unit)? = null,
    val onHideKeyboard: (() -> Unit)? = null,
    val onSwitchKeyboard: (() -> Unit)? = null,
    val onSwitchSystemIme: ((String) -> Unit)? = null,
    val onOpenSystemImeSettings: (() -> Unit)? = null,
    val onBottomLiftDragSelectHaptic: (() -> Unit)? = null,
    val onToolbarEditingAction: ((String) -> Unit)? = null,
    val onCommitImage: ((String) -> Unit)? = null,
    val onVoiceModeChange: ((Boolean) -> Unit)? = null,
    val onVoiceStickyToggle: (() -> Unit)? = null,
    val onVoiceHoldStart: (() -> Unit)? = null,
    val onVoiceHoldEnd: (() -> Unit)? = null,
    val onVoiceHoldEndAutoSend: ((Boolean) -> Unit)? = null,
    val onVoiceHoldCancel: (() -> Unit)? = null,
    val onVoiceNormalLock: (() -> Unit)? = null,
    val onVoiceContinuousLock: (() -> Unit)? = null,
    val onFloatingVoicePadChange: ((Boolean) -> Unit)? = null,
    val onFloatingVoicePadContinuousToggle: (() -> Unit)? = null,
    val onFloatingVoicePadTouchRegionsChanged: ((List<android.graphics.Rect>) -> Unit)? = null,
    val onPageDown: (() -> Unit)? = null,
    val onPageUp: (() -> Unit)? = null,
    val onCursorMove: ((Int) -> Unit)? = null,
    val onCursorMoveVertical: ((Int) -> Unit)? = null,
    val onGestureAction: ((GestureAction, String) -> Unit)? = null,
    /** 工具栏与菜单同时更新：排列编辑器跨区拖动后一次保存。 */
    val onUpdateQuickActions: ((com.kingzcheung.xime.keyboard.QuickActionLayout) -> Unit)? = null,
    /**
     * 插件工具栏按钮点击（manifest 声明的 action，如 open_panel）触发。
     * 宿主据此打开对应插件的通用面板。
     */
    val onOpenToolPanel: ((pluginId: String) -> Unit)? = null,
    /**
     * 通用工具面板关闭。
     */
    val onToolPanelClose: (() -> Unit)? = null,
    /**
     * 通用工具面板候选条目点击（AI 生成结果上屏，宿主处理选区替换/追加）。
     */
    val onToolPanelItemClick: ((com.kingzcheung.xime.plugin.core.api.PluginResultItem) -> Unit)? = null,
    /**
     * passive 纯展示面板的 action 节点点击（InfoPanel）：通知插件 actionId 并刷新面板数据。
     */
    val onToolPanelAction: ((actionId: String) -> Unit)? = null,
    /** 工具栏长按插件按钮：取插件给的长按列表（翻译的目标语言）；没有就是 null。 */
    val onToolPanelQuickOptions: (suspend (pluginId: String) -> com.kingzcheung.xime.keyboard.PressMenuOptions?)? = null,
    /** 长按列表里选了一项：翻译栏开着就换，没开就打开再换。 */
    val onToolPanelQuickSelect: ((pluginId: String, key: String, option: String) -> Unit)? = null,
    /**
     * 通用工具面板输入框焦点变化。
     */
    val onToolPanelFocusChange: ((Boolean) -> Unit)? = null,
    /** 翻译栏（display: live）里的字变了。 */
    val onToolPanelTextChange: ((String) -> Unit)? = null,
    /** Clipboard search bar: open (from the clipboard board), close, submit to the board, paste a result. */
    val onClipboardSearchOpen: (() -> Unit)? = null,
    val onClipboardSearchClose: (() -> Unit)? = null,
    val onClipboardSearchSubmit: (() -> Unit)? = null,
    val onClipboardSearchSelect: ((String) -> Unit)? = null,
    val onClipboardSearchSplit: ((String) -> Unit)? = null,
    val onClipboardSearchImageSelect: ((com.kingzcheung.xime.clipboard.ClipboardImage) -> Unit)? = null,
    /** 剪贴板长按「翻译」：用 AI 改写翻这条记录；[clipboardTranslateAvailable] 为 false 时菜单里没有这一项。 */
    val onClipboardTranslate: ((String) -> Unit)? = null,
    val clipboardTranslateAvailable: () -> Boolean = { false },
    val onKeyboardModeChange: ((Boolean) -> Unit)? = null,
    val onDismissDeploying: (() -> Unit)? = null,
    val onFloatingModeChange: ((Boolean) -> Unit)? = null,
    val onFloatingKeyboardDrag: ((dx: Float, dy: Float) -> Unit)? = null,
    val onFloatingKeyboardDragEnd: (() -> Unit)? = null,
    /** 调节界面确认：保存新的悬浮旋转角（度）。位置随调节结果一起保存。 */
    val onFloatingKeyboardRotate: ((degrees: Float) -> Unit)? = null,
    /** 普通悬浮态拖四角角标松手：保存新的悬浮宽高与位置（不经过调节界面）。 */
    val onFloatingKeyboardResize: ((widthDp: Int, heightDp: Int, offsetXDp: Int, bottomOffsetDp: Int) -> Unit)? = null,
    val onT9ReplaceFullPinyin: ((String) -> Unit)? = null,
    /**
     * 回退最近一次 T9 半提交：清除累积的半提交文本（及输入框中已上屏的文字）。
     * @param count 需回删的文本长度（由 C++ T9UndoManager 计算并消费）
     */
    val onT9RightCommitUndone: ((Int) -> Unit)? = null,
    /**
     * T9 键盘切换离开（至数字/英文键盘）时调用。
     * 服务层负责提交首位候选词并清理 T9 状态。
     */
    val onT9SwitchAway: (() -> Unit)? = null,
    /** 与普通九键触摸共用 FIFO，字面提交也等待之前的输入。 */
    var onT9RunLiteralInput: ((suspend () -> Unit) -> Unit)? = null,
    /**
     * T9 键盘状态变更后通知服务层刷新 UI（候选区、preedit 等）。
     * 携带 flush 后一次取回的 composition，服务层直接应用，避免内部重复 getComposition。
     */
    var onT9RefreshComposition: ((RimeComposition, List<com.kingzcheung.xime.service.T9CandidateInjection>) -> Unit)? = null,
    /** T9 候选词变换（hotPath 插件能力）：T9 控制器后台取数后调用，
     *  返回带引擎锚点的插件候选注入列表（text 追加项），null/空 = 不干预。 */
    val onTCandidateTransform: ((RimeProcessResult) -> List<com.kingzcheung.xime.service.T9CandidateInjection>?)? = null,
    val onShowQuickSendForm: (() -> Unit)? = null,
    val onShowFavoriteAddForm: ((returnToFavorites: Boolean) -> Unit)? = null,
    /**
     * 从剪贴板面板主动拉取远端剪贴板内容（仅剪贴板同步已启用时非空）。
     * 由剪贴板面板导航头的「拉取」按钮触发。
     */
    val onClipboardPullRemote: (() -> Unit)? = null,
    val onHideQuickSendForm: (() -> Unit)? = null,
    val onQuickSendEditItem: ((Long, String, String) -> Unit)? = null,
    val onReviewOcrText: ((String) -> Unit)? = null,
    val onRetakeOcr: (() -> Unit)? = null,
    val onEditFavoriteTextItem: ((Long, String, String, String) -> Unit)? = null,
    val canEditEnglishWord: ((String) -> Boolean)? = null,
    val onEditEnglishMemoryWord: ((String) -> Unit)? = null,
    val onSaveEnglishMemoryWord: ((String, String) -> com.kingzcheung.xime.settings.EnglishWordMemory.RenameResult)? = null,
    val onQuickSendFormFocusChange: ((Boolean) -> Unit)? = null,
    /** 快捷发送表单"触发编码"输入框焦点变化（决定按键输入路由到编码框）。 */
    val onQuickSendCodeFocusChange: ((Boolean) -> Unit)? = null,
    /** 常用语表单"标题"输入框焦点变化（决定按键输入路由到标题框）。 */
    val onQuickSendTitleFocusChange: ((Boolean) -> Unit)? = null,
    /**
     * 切到语音/手写前调用。
     * 服务层负责上屏首位候选词或待确认英文，再由键盘层切换布局。
     */
    val onCommitCandidateBeforeModeChange: (() -> Unit)? = null,
    /** 打拼音时切到数字面板、按中/英键：按打的字母原样上屏（不上屏首选，Gboard 规则，用户 2026-10-24）。 */
    val onCommitTypedBeforeModeChange: (() -> Unit)? = null,
    /** Explicit symbol categories commit the chosen glyph without width conversion. */
    val onCommitExactText: ((String) -> Unit)? = null,
    val onDeleteKaomoji: ((String?) -> String?)? = null,
    val onJapaneseKanaAction: ((JapaneseKanaAction) -> Unit)? = null,
    /** Create a gesture-local editor; its argument is the net number of characters to remove
     *  before the caret, or minus the number to remove after it (right swipe = forward delete). */
    val startDeleteDrag: (() -> DeleteDragSession)? = null,
    val isDeleteDragging: () -> Boolean = { false },
    val undo: UndoCallbacks = UndoCallbacks(),
) {
    val startDeleteHold: (() -> DeleteHoldSession)? get() = undo.startDeleteHold
    val onUndoForget: (() -> Unit)? get() = undo.onUndoForget
    val onDismissForgetUndo: (() -> Unit)? get() = undo.onDismissForgetUndo
    val onDismissVoiceNotice: (() -> Unit)? get() = undo.onDismissVoiceNotice
}

/** 撤回、撤销回调。 */
data class UndoCallbacks(
    /** 删除键按住连删开始：返回的会话在松手时结束，这次删掉的字能下滑撤回。 */
    val startDeleteHold: (() -> DeleteHoldSession)? = null,
    /** 长按删除候选后键盘顶上的「撤销」：把刚删的放回。 */
    val onUndoForget: (() -> Unit)? = null,
    /** 左右滑走「已忘记...」提示条：仅收起提示。 */
    val onDismissForgetUndo: (() -> Unit)? = null,
    /** 左右滑走顶部语音提示条：仅收起提示。 */
    val onDismissVoiceNotice: (() -> Unit)? = null,
    /** 候选栏右侧「辅」键切换双拼辅助码。 */
    val onToggleAuxCode: (() -> Unit)? = null,
)
