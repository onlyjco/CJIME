package com.kingzcheung.xime.service

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.util.Log
import com.kingzcheung.xime.settings.KeyboardHeightProfiles
import android.view.KeyEvent
import android.view.KeyCharacterMap
import android.view.View
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.keyboard.KeyboardPanelLaunch
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputConnection
import com.kingzcheung.xime.data.KaomojiData
import android.view.inputmethod.InputContentInfo
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import com.kingzcheung.xime.ui.keyboard.LocalStretchFactor
import com.kingzcheung.xime.ui.keyboard.LocalClipboardPanelExpansion
import com.kingzcheung.xime.ui.keyboard.clipboardPanelBounds
import com.kingzcheung.xime.ui.keyboard.clipboardPanelCanExpand
import com.kingzcheung.xime.ui.keyboard.rememberClipboardPanelExpansion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.ui.keyboard.KeyboardResizeOverlay
import com.kingzcheung.xime.ui.keyboard.ProtectedKeyboardSize
import com.kingzcheung.xime.ui.keyboard.KeyboardDockTarget
import com.kingzcheung.xime.ui.keyboard.rectInHost
import com.kingzcheung.xime.ui.keyboard.KeyboardAspectLimits
import com.kingzcheung.xime.ui.keyboard.letterKeyboardDefaults
import com.kingzcheung.xime.ui.keyboard.keyboardPhysicalMetrics
import com.kingzcheung.xime.ui.keyboard.protectKeyboardSize
import com.kingzcheung.xime.ui.keyboard.floatingFooterHeightDp
import com.kingzcheung.xime.ui.keyboard.HardwareKeyboardCandidateBar
import com.kingzcheung.xime.ui.keyboard.HardwareKeyboardToolbar
import com.kingzcheung.xime.ui.keyboard.HardwareToolbarPosition
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.asCoroutineDispatcher
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kingzcheung.xime.MainActivity
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.ui.keyboard.KeyboardCallbacks
import com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import com.kingzcheung.xime.association.AssociationService
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.clipboard.sync.ClipboardSyncBridge
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.core.api.TOOL_PANEL_SETTINGS_ACTION
import com.kingzcheung.xime.plugin.core.api.TOOL_PANEL_EDIT_ACTION
import com.kingzcheung.xime.plugin.core.api.TOOL_PANEL_EDITING_DISPLAY
import com.kingzcheung.xime.plugin.core.api.ToolPlugin
import com.kingzcheung.xime.plugin.core.api.ToolResult
import com.kingzcheung.xime.plugin.core.lua.PluginEvent
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.speech.RecognitionState
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.rime.buildT9DisplayState
import com.kingzcheung.xime.rime.inlineOffset
import com.kingzcheung.xime.rime.resolveRimeCandidateIndex

import com.kingzcheung.xime.settings.SchemaConfigHelper
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardView
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import com.kingzcheung.xime.ui.keyboard.isHandwritingSchema
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.keyboardBackground
import com.kingzcheung.xime.ui.theme.keyboardBackgroundBesideCard
import com.kingzcheung.xime.ui.theme.keyboardBackgroundBelowCard
import com.kingzcheung.xime.ui.theme.visualMaterial
import com.kingzcheung.xime.ui.keyboard.isBottomDocked
import com.kingzcheung.xime.ui.keyboard.HardwareCandidateRow
import com.kingzcheung.xime.ui.keyboard.CandidateBarVisuals
import com.kingzcheung.xime.ui.keyboard.NavigationStripBelowCard
import com.kingzcheung.xime.ui.keyboard.BottomLiftSystemInsetCursorStrip
import kotlin.math.roundToInt
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.util.FileLogger
import com.kingzcheung.xime.util.PreeditMergeHelper
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.keyboard.ActionExecutor
import com.kingzcheung.xime.keyboard.KeyboardPage
import com.kingzcheung.xime.keyboard.underlyingPage
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.keyboard.ToolbarButtonItem
import com.kingzcheung.xime.plugin.core.api.PluginResultItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.os.Bundle
import android.view.inputmethod.InlineSuggestion
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.Window
import androidx.annotation.RequiresApi
import androidx.core.view.updateLayoutParams
import java.io.File
import java.io.FileInputStream
import com.kingzcheung.xime.platform.AndroidPlatform

object QuickSendFormEditTextHolder {
    var editText: android.widget.EditText? = null
    /** 单行英文记忆编辑弹窗注册的保存动作，供右下角「完成」键触发。 */
    var onSubmit: (() -> Unit)? = null
}

/** 快捷发送表单的触发编码输入框 holder（与内容输入框独立）。 */
object QuickSendFormCodeEditTextHolder {
    var editText: android.widget.EditText? = null
}

/** 常用语表单的可选标题输入框 holder（与正文、编码输入框独立）。 */
object QuickSendFormTitleEditTextHolder {
    var editText: android.widget.EditText? = null
}

/** 通用工具面板输入框 holder（与快捷发送独立，避免互相覆盖）。 */
object ToolPanelEditTextHolder {
    private class InlineComposingMarker
    private class InlineComposingColor(color: Int) : android.text.style.ForegroundColorSpan(color)
    private class InlineComposingUnderline : android.text.style.UnderlineSpan()

    var editText: android.widget.EditText? = null
    @Volatile var suppressWatcher: Boolean = false
    private var lastAppliedUnderlineRanges: List<IntRange> = emptyList()
    private var lastAppliedErrorRanges: List<IntRange> = emptyList()

    fun clearInlineComposing(et: android.widget.EditText) {
        val editable = et.text ?: return
        val markers = editable.getSpans(0, editable.length, InlineComposingMarker::class.java)
        lastAppliedUnderlineRanges = emptyList()
        lastAppliedErrorRanges = emptyList()
        if (markers.isEmpty()) return
        val prev = suppressWatcher
        suppressWatcher = true
        try {
            var cursorRestore = -1
            for (marker in markers) {
                val start = editable.getSpanStart(marker)
                val end = editable.getSpanEnd(marker)
                editable.removeSpan(marker)
                if (start >= 0 && end >= start && end <= editable.length) {
                    editable.getSpans(start, end, InlineComposingColor::class.java).forEach { editable.removeSpan(it) }
                    editable.getSpans(start, end, InlineComposingUnderline::class.java).forEach { editable.removeSpan(it) }
                    if (end > start) {
                        editable.delete(start, end)
                        cursorRestore = start
                    }
                }
            }
            if (cursorRestore >= 0) {
                try { et.setSelection(cursorRestore.coerceIn(0, editable.length)) } catch (_: Exception) {}
            }
        } finally {
            suppressWatcher = prev
        }
    }

    /**
     * 对齐普通输入框（sentenceCodeHighlight）的编码显示规则：
     * 普通输入保持正常字色且不加下划线；仅滑行片段（underlineRanges）加下划线；仅纠错字（errorRanges）标红。
     */
    fun setInlineComposing(
        et: android.widget.EditText,
        preedit: String,
        underlineRanges: List<IntRange> = emptyList(),
        errorRanges: List<IntRange> = emptyList(),
        errorColor: Int = 0xFFE53935.toInt(),
    ) {
        val editable = et.text ?: return
        val markers = editable.getSpans(0, editable.length, InlineComposingMarker::class.java)
        if (markers.size == 1 && underlineRanges == lastAppliedUnderlineRanges && errorRanges == lastAppliedErrorRanges) {
            val s = editable.getSpanStart(markers[0])
            val e = editable.getSpanEnd(markers[0])
            if (s >= 0 && e >= s && e <= editable.length && editable.subSequence(s, e).toString() == preedit) {
                return
            }
        }
        val prev = suppressWatcher
        suppressWatcher = true
        try {
            clearInlineComposing(et)
            if (preedit.isNotEmpty()) {
                val selA = et.selectionStart.coerceIn(0, editable.length)
                val selB = et.selectionEnd.coerceIn(0, editable.length)
                val start = minOf(selA, selB)
                val end = maxOf(selA, selB)
                editable.replace(start, end, preedit)
                val spanEnd = (start + preedit.length).coerceAtMost(editable.length)
                if (spanEnd > start) {
                    val flags = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    editable.setSpan(InlineComposingMarker(), start, spanEnd, flags)
                    for (r in underlineRanges) {
                        val us = (start + r.first).coerceIn(start, spanEnd)
                        val ue = (start + r.last + 1).coerceIn(us, spanEnd)
                        if (ue > us) {
                            editable.setSpan(InlineComposingUnderline(), us, ue, flags)
                        }
                    }
                    for (r in errorRanges) {
                        val es = (start + r.first).coerceIn(start, spanEnd)
                        val ee = (start + r.last + 1).coerceIn(es, spanEnd)
                        if (ee > es) {
                            editable.setSpan(InlineComposingColor(errorColor), es, ee, flags)
                        }
                    }
                }
                lastAppliedUnderlineRanges = underlineRanges
                lastAppliedErrorRanges = errorRanges
                try { et.setSelection(spanEnd) } catch (_: Exception) {}
            }
        } finally {
            suppressWatcher = prev
        }
    }

    fun committedText(et: android.widget.EditText): String {
        val editable = et.text ?: return ""
        val markers = editable.getSpans(0, editable.length, InlineComposingMarker::class.java)
        if (markers.isEmpty()) return editable.toString()
        val sb = StringBuilder(editable.length)
        val ranges = markers.mapNotNull { m ->
            val s = editable.getSpanStart(m)
            val e = editable.getSpanEnd(m)
            if (s >= 0 && e > s && e <= editable.length) s to e else null
        }.sortedBy { it.first }
        var pos = 0
        for ((s, e) in ranges) {
            if (s > pos) sb.append(editable, pos, s)
            if (e > pos) pos = e
        }
        if (pos < editable.length) sb.append(editable, pos, editable.length)
        return sb.toString()
    }
}

/**
 * T9 九键 partial commit 段：右选部分提交时累积的（文本, 拼音）对。
 * 文本用于 preedit 拼接与上屏，拼音用于用户词典调频/回滚，两者同源同步维护。
 */
data class T9PartialSegment(val text: String, val pinyin: String)

class XimeInputMethodService : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner, ActionExecutor {

    companion object {
        /** 键盘与语音悬浮条互换、悬浮条进出时内容下沉/上浮的距离。 */
        private const val CONTENT_SHIFT_DP = 24f
        /** 收起键盘后等系统下滑动画播完再拆玻璃模糊窗口（动画约 0.2–0.4 秒）。 */
        private const val GLASS_BLUR_HIDE_DELAY_MS = 1_000L
        /** 键盘收起后多久卸载手写模型：游戏、聊天里一句一句发，收起再弹出通常在这之内。 */
        private const val HANDWRITING_RELEASE_DELAY_MS = 30_000L
        /** 收起后多久让键盘界面停下：收起动画和收起时的界面清理都在这之内做完。 */
        private const val HIDDEN_QUIET_DELAY_MS = 1_500L
        /** 悬浮条出现、上一段收尾后稍等再开麦：避开键盘弹出动画和发送后输入框的重启。 */
        private const val VOICE_PILL_RESUME_DELAY_MS = 500L
        /** 实体键盘右 Alt 按住说话防误触阈值（毫秒）。 */
        private const val RIGHT_ALT_VOICE_HOLD_MS = 260L
        internal const val TAG = "XimeInputMethodService"
        private const val DARK_MODE_LIGHT = 0
        private const val DARK_MODE_DARK = 1
        private const val DARK_MODE_SYSTEM = 2
        private const val HARDWARE_CANDIDATE_BAR_HEIGHT = 72
        internal const val SAFE_TEXT_LIMIT = 262144
        /** 剪贴板长按「翻译」交给的插件（AI 改写，它有「翻译」动作 `mode:translate`）。 */
        internal const val CLIPBOARD_TRANSLATE_PLUGIN_ID = "com.kingzcheung.xime.plugin.ai_rewrite"

    }

    /** release 构建不输出调试日志，减少 logcat 写入开销。 */
    private fun debugLog(msg: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, msg)
        }
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    @Volatile
    internal var destroying = false
        private set
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    /** 输入会话要的状态（有输入框为 RESUMED，否则 STARTED）；键盘收起静下来时先记着，弹出再还原。 */
    private var inputLifecycleResumed = false
    /** 键盘收起超过 [HIDDEN_QUIET_DELAY_MS]：界面不画、Compose 帧钟停（见 [quietHiddenKeyboard]）。 */
    private var hiddenQuiet = false

    /** 输入会话开始/结束：只记要的状态；收起静下来时不真的回到 STARTED，免得帧钟又走起来。 */
    private fun setInputLifecycleResumed(resumed: Boolean) {
        inputLifecycleResumed = resumed
        if (destroying || hiddenQuiet || lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        if (!resumed && !lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        lifecycleRegistry.handleLifecycleEvent(
            if (resumed) Lifecycle.Event.ON_RESUME else Lifecycle.Event.ON_PAUSE)
    }

    /**
     * 键盘收起后让键盘界面彻底停下（用户 11-23：电池页 CyIME 大多算在后台）。
     *
     * 系统收起输入法只是把窗口藏起来，输入法自己的视图仍算可见、Compose 的帧钟也一直走（生命周期从不到 STOP），
     * 收起期间任何动画、计时器改的状态都会照样重组、重画，只是画了没人看见。他手机上：键盘收起亮屏 4 小时 54 分
     * 耗电 54.7 mAh，比打字的 49 分钟（33 mAh）还多；熄屏没有帧，几乎不耗。
     *
     * 这里在收起 [HIDDEN_QUIET_DELAY_MS] 后：生命周期退到 CREATED（Compose 帧钟暂停，重组和按帧的动画都停，
     * 按生命周期收的数据流也停），键盘根视图设为 INVISIBLE（再有失效也不画）。弹出（onStartInputView /
     * onWindowShown）时先恢复，再画第一帧。
     */
    private val quietHiddenKeyboard = Runnable {
        if (imeWindowShown || hiddenQuiet) return@Runnable
        hiddenQuiet = true
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        if (::keyboardContainer.isInitialized) keyboardContainer.visibility = View.INVISIBLE
    }

    private fun wakeHiddenKeyboard() {
        mainHandler.removeCallbacks(quietHiddenKeyboard)
        if (!hiddenQuiet) return
        hiddenQuiet = false
        if (::keyboardContainer.isInitialized) keyboardContainer.visibility = View.VISIBLE
        lifecycleRegistry.currentState = if (inputLifecycleResumed) Lifecycle.State.RESUMED else Lifecycle.State.STARTED
    }

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    internal val rimeEngine = RimeEngine.getInstance()
    internal val inputReadiness = InputReadiness(android.os.SystemClock::uptimeMillis)
    private val inputDrops = InputDropLog(android.os.SystemClock::uptimeMillis, { FileLogger.w("InputDrop", it) })
    /** When the current editor connection started; only for [noteInputDropped]. */
    private var editorStartedAt = 0L

    /** Logs input refused while no overlay explains it; see [InputDropLog]. Reason and gate state only. */
    internal fun noteInputDropped(reason: String) = inputDrops.drop(reason) {
        val editor = currentInputEditorInfo
        "${inputReadiness.describe()} deploying=${uiState.value.isDeploying} " +
            "pendingCommit=${keyRouter.hasPendingCandidateCommit} queued=${inputCommands.hasPendingCommands} " +
            "editorAgeMs=${android.os.SystemClock.uptimeMillis() - editorStartedAt} " +
            "app=${editor?.packageName} inputType=0x${Integer.toHexString(editor?.inputType ?: 0)} " +
            "connection=${currentInputConnection != null} shown=$isInputViewShown"
    }
    
    internal lateinit var clipboardManager: ClipboardManager

    internal var clipboardSyncBridge: ClipboardSyncBridge? = null
    private val clipboardRelayStateListener: () -> Unit = {
        mainHandler.post { updateClipboardSync() }
    }
    
    internal lateinit var keyboardContainer: VoiceKeyboardContainer
    
    internal val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var runtimeObserver: com.kingzcheung.xime.runtime.adaptation.RuntimeObserver? = null

    /** P1 observes proposals only; no feature subscribes to them as an execution policy yet. */
    private fun startRuntimeObservation() {
        if (runtimeObserver == null) {
            runtimeObserver = com.kingzcheung.xime.runtime.adaptation.RuntimeObserver(
                CoroutineScope(serviceScope.coroutineContext + Dispatchers.IO),
                com.kingzcheung.xime.runtime.adaptation.AndroidRuntimeSignalSource(this),
                { com.kingzcheung.xime.runtime.adaptation.RuntimePreferences.read(this) },
                onProposalChanged = { observation ->
                    FileLogger.i("RuntimeObservation", "observation only: generation=${observation.generation}, memory=${observation.capabilities.memoryEstimate}, " +
                        "animation=${observation.proposal.animation.proposed}/${observation.proposal.animation.reasons}, " +
                        "keyGlow=${observation.proposal.keyGlow.proposed}/${observation.proposal.keyGlow.reasons}, " +
                        "neuralAdmission=${observation.proposal.neuralPrediction.proposed}/${observation.proposal.neuralPrediction.reasons}, " +
                        "correctionAdmission=${observation.proposal.voiceCorrection.proposed}/${observation.proposal.voiceCorrection.reasons}")
                },
                periodicWhenIdle = false,
            )
        }
        runtimeObserver?.start()
    }
    @Volatile private var keyProcessingThread: Thread? = null
    private var inputStallWatchdog: InputStallWatchdog? = null
    internal val keyProcessingDispatcher = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread({
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY) }
            r.run()
        }, "key-process").also { it.isDaemon = true; keyProcessingThread = it }
    }.asCoroutineDispatcher()
    
    private val inputLatencyWindow = InputLatencyWindow()
    private val inputLatencyByKind = InputLatencyByKind()
    internal val inputCommands = com.kingzcheung.xime.rime.InputCommandQueue(serviceScope, keyProcessingDispatcher,
        reportLatency = { wait, execution ->
            if (wait >= 100 || execution >= 100) FileLogger.w("InputLatency", "queue_wait_ms=$wait action_ms=$execution")
            inputLatencyWindow.record(wait, execution)?.let { timing ->
                // The old 100 ms alarm misses a persistent extra display frame.
                // Report at most once per 64 actions, without logging what was typed.
                if (timing.totalP95Ms >= 16) FileLogger.w("InputLatencyWindow",
                    "actions=${timing.samples} total_median_ms=${timing.totalMedianMs} " +
                        "total_p95_ms=${timing.totalP95Ms} total_max_ms=${timing.totalMaxMs} " +
                        "queue_p95_ms=${timing.waitP95Ms} action_p95_ms=${timing.executionP95Ms}")
            }
        }, reportFailure = { failure ->
            FileLogger.e("InputLifecycle", "Input action failed; subsequent input remains active", failure)
        }, reportSample = { sample ->
            // 按动作类别分别给分位数，区分按键解码、选词、停顿重排与主线程等待；不记按键内容。
            inputLatencyByKind.record(sample)?.let { s ->
                FileLogger.w("InputLatencyKind", "kind=${s.kind} n=${s.samples} total_p50_ms=${s.totalP50} " +
                    "total_p95_ms=${s.totalP95} total_max_ms=${s.totalMax} queue_p95_ms=${s.waitP95} " +
                    "exec_p50_ms=${s.executionP50} exec_p95_ms=${s.executionP95} " +
                    "engine_p50_ms=${s.engineP50} engine_p95_ms=${s.engineP95} engine_max_ms=${s.engineMax}")
            }
        }, onSubmit = {
            inputStallWatchdog?.notifyActivity()
        })
    internal val uiEventChannel = Channel<suspend () -> Unit>(Channel.CONFLATED)

    init {
        serviceScope.launch(Dispatchers.Main) {
            consumeInputUiUpdates(uiEventChannel) { failure ->
                FileLogger.e(TAG, "Candidate UI update failed; keeping subsequent updates active", failure)
            }
        }
    }
    
    internal val mainHandler = Handler(Looper.getMainLooper())
    
    internal val uiState = mutableStateOf(InputUIState())
    internal val candidateState = mutableStateOf(CandidateState())
    internal val glideCandidatePreview = mutableStateOf("")
    internal val glideRimePreview = mutableStateOf<com.kingzcheung.xime.rime.RimeProcessResult?>(null)
    internal val glideEnglishPreview = mutableStateOf<com.kingzcheung.xime.ui.keyboard.GlideEnglishPreview?>(null)
    private val clipboardItemsState = mutableStateOf<List<com.kingzcheung.xime.clipboard.ClipboardItem>>(emptyList())
    private val voiceAmplitudeState = mutableFloatStateOf(0f)
    private val voiceSpectrumState = mutableStateOf(FloatArray(16))
    /** 实体键盘 Caps Lock 状态，按键事件到达即更新，供收起栏显示 ⇪。 */
    private val hardwareCapsLockState = mutableStateOf(false)
    private val quickSendItemsState = mutableStateOf<List<com.kingzcheung.xime.clipboard.ClipboardItem>>(emptyList())
    internal val recentClipboardItemsState = mutableStateOf<List<com.kingzcheung.xime.clipboard.ClipboardItem>>(emptyList())
    /** 构建候选栏剪贴板胶囊方案（12 秒连续双胶囊左新右旧 + 可选最新项链接拆分，保证最多 2 个胶囊）。 */
    internal fun clipboardBarPresentation(
        items: List<com.kingzcheung.xime.clipboard.ClipboardItem>,
    ): com.kingzcheung.xime.clipboard.ClipboardBarPresentation =
        com.kingzcheung.xime.clipboard.buildClipboardBarPresentation(
            items = items,
            splitEnabled = com.kingzcheung.xime.clipboard.clipboardSplitsInCandidateBar(this),
        )

    /** 剪贴板胶囊点选上屏后，按当前未消费池立即顺次递补并同步防重快照，避免 collector 重复刷新抖动。 */
    internal fun updateRecentClipboardAfterSelection(
        remainingItems: List<com.kingzcheung.xime.clipboard.ClipboardItem>,
    ) {
        recentClipboardItemsState.value = remainingItems
        val showCopied = com.kingzcheung.xime.clipboard.clipboardShowsInCandidateBar(this)
        val imageNow = clipboardManager.images.preview.value?.takeIf {
            showCopied && it.timestamp >= (remainingItems.maxOfOrNull { item -> item.timestamp } ?: 0)
        }
        val smsText = clipboardManager.verificationCode.value?.text
        clipboardBarSeen = Triple(remainingItems, imageNow, smsText)
        if (remainingItems.isEmpty() && imageNow == null) {
            candidateState.value = candidateState.value.copy(
                isShowingRecentClipboard = false,
                clipboardExtractedCount = 0,
                clipboardDualItems = false,
                clipboardImage = null,
                smsVerificationCode = smsText,
                candidates = emptyList(),
                candidateComments = emptyList(),
            )
        } else {
            val presentation = clipboardBarPresentation(remainingItems)
            candidateState.value = candidateState.value.copy(
                candidates = presentation.shownTexts,
                clipboardExtractedCount = presentation.extractedCount,
                clipboardDualItems = presentation.isDualItems,
                clipboardImage = imageNow,
                smsVerificationCode = smsText,
                candidateComments = emptyList(),
                isShowingRecentClipboard = presentation.choices.isNotEmpty() || imageNow != null,
            )
        }
    }


    private val bottomInsetPxState = mutableStateOf(0)
    private val fixedBottomInsetPxState = mutableStateOf(0)
    private val fixedMinimumInsetPxState = mutableStateOf(0)
    private val floatingMinimumInsetPxState = mutableStateOf(0)
    private var hasMeasuredBottomInsets = false

    private fun floatingMinimumBottomDp() = imeBottomSpaceDp(floatingMinimumInsetPxState.value, resources.displayMetrics.density)
    private fun suggestedBottomDp() = imeBottomSpaceDp(bottomInsetPxState.value, resources.displayMetrics.density)

    private fun updateKeyboardBottomInsets(insets: android.view.WindowInsets?) {
        // 窗口切换时 null 是尚未上报，不代表系统栏已消失。首次出现先保守估算。
        if (insets == null && hasMeasuredBottomInsets) return
        val win = window.window
        val normal = if (insets != null) extractBottomInset(insets, win) else
            (tryGetNavBarHeightDp(this, win) * resources.displayMetrics.density).roundToInt()
        if (insets != null) hasMeasuredBottomInsets = true
        val previousSuggestion = suggestedBottomDp()
        bottomInsetPxState.value = normal
        // 底部是哪种导航只判断一次（决策表 classifyBottomNav），固定键盘、悬浮键盘和诊断行都用这一份。
        val reading = if (win != null && insets != null) readBottomNav(insets, this, win) else null
        val position = SettingsPreferences.keyboardBottomPosition(this)
        val minimum = if (win != null && insets != null && reading != null)
            fixedKeyboardMinimumInsetPx(insets, win, normal, position, reading) else normal
        fixedMinimumInsetPxState.value = minimum
        // 悬浮键盘下限与固定键盘共用同一决策表：手势导航与「贴到最底」均可贴至屏底，三键/任务栏避开系统导航栏。
        floatingMinimumInsetPxState.value = if (win != null && insets != null && reading != null)
            floatingMinimumInsetPx(win, insets, normal, reading, position)
        else fallbackFloatingMinimumInsetPx(this, minimum)
        fixedBottomInsetPxState.value = if (win != null && insets != null)
            fixedKeyboardBottomInsetPx(insets, win, normal, minimum) else normal
        // 设置页的「底部留白校准」看不到输入法窗口，记下这次量到的系统抬高高度。
        if (insets != null) {
            val navButtonsDp = imeBottomSpaceDp(reading?.imeButtonsPx ?: 0, resources.displayMetrics.density)
            val measuredSystemLiftDp = maxOf(suggestedBottomDp(), navButtonsDp)
            val resolvedSystemLiftDp = if (measuredSystemLiftDp >= 28) measuredSystemLiftDp
                else SettingsPreferences.DEFAULT_SYSTEM_LIFT_HEIGHT_DP
            SettingsPreferences.setKeyboardBottomSystemHeightDp(this, resolvedSystemLiftDp)
        }
        val state = uiState.value
        if (state.isFloatingMode && !state.showKeyboardResize && previousSuggestion != suggestedBottomDp() &&
            SettingsPreferences.getFloatingOffsetY(this, resources.configuration.screenWidthDp > resources.configuration.screenHeightDp, -1) < 0) {
            uiState.value = state.copy(floatingOffsetY = suggestedBottomDp())
        }
    }

    /**
     * 固定卡片的位置变了就自检一次底边：输入法窗口没铺到屏幕底边就让它铺到底（[checkImeWindowReachesScreenBottom]），
     * 并记下卡片底下实际空出多少、按规则该空多少，手机上一看日志就知道那条是谁留的。
     */
    private fun checkFixedKeyboardBottom(cardBottomInWindowPx: Int, expectedGapDp: Int) {
        val win = window.window ?: return
        val windowGap = checkImeWindowReachesScreenBottom(win)
        val cardGap = win.decorView.height - cardBottomInWindowPx
        val expected = (expectedGapDp * resources.displayMetrics.density).roundToInt()
        FileLogger.d(TAG, "bottom-edge: windowGap=$windowGap cardGap=$cardGap expected=$expected " +
            "minimum=${fixedMinimumInsetPxState.value} suggestion=${bottomInsetPxState.value}")
    }

    internal fun keyboardBottomSpaceDp(state: InputUIState): Int = imeBottomSpaceDp(
        if (state.isFloatingMode || state.isCompact || state.voiceCollapsed) bottomInsetPxState.value
        else fixedBottomInsetPxState.value,
        resources.displayMetrics.density,
    )

    // The overlay uses the full window. Keep its existing visible-bar fallback in automatic mode.
    private fun fixedClipboardBottomDp(fixedDp: Int, visibleBarDp: Int): Int =
        if (fixedBottomInsetPxState.value == bottomInsetPxState.value) maxOf(fixedDp, visibleBarDp) else fixedDp
    // Connection changes must also recompose the full screen keyboard when compact stays false.
    private var hardwareKeyboardDisplay by mutableStateOf(HardwareKeyboardDisplayState())
    private var settingsPreviewEditor by mutableStateOf(false)
    private var settingsPreviewPanel by mutableStateOf<KeyboardPanelLaunch.Panel?>(null)
    private var settingsExample by mutableStateOf(KeyboardPanelLaunch.Example.Keyboard)
    private val previewCandidates = CandidateState(inputText = "shili", preeditText = "shi li",
        isComposing = true, candidates = listOf("示例", "实例", "实力", "事例"))
    private var settingsResizeBounds: android.graphics.Rect? = null

    private fun allowSettingsPreviewTouch(event: android.view.MotionEvent): Boolean {
        if (!settingsPreviewEditor) return true
        val origin = IntArray(2)
        keyboardContainer.getLocationInWindow(origin)
        val x = (origin[0] + event.x).toInt()
        val y = (origin[1] + event.y).toInt()
        val bounds = when {
            settingsPreviewPanel == KeyboardPanelLaunch.Panel.RESIZE && uiState.value.showKeyboardResize -> settingsResizeBounds
            else -> null
        } ?: run {
            // 只读预览被点：请设置页打开试打框，焦点换到真实输入框后这副键盘就能直接打字。调节面板打开时不算。
            if (settingsPreviewPanel == null && event.actionMasked == android.view.MotionEvent.ACTION_DOWN)
                KeyboardPanelLaunch.typingRequested = true
            return false
        }
        return bounds.contains(x, y)
    }
    internal val hasHardwareKeyboard: Boolean get() = hardwareKeyboardDisplay.connected
    private val hardwareGamePackages = HardwareGamePackages { HardwareGamePassthrough.isGame(packageManager.getApplicationInfo(it, 0)) }
    /** 动态背景：当前输入框所在应用是游戏时不动（和游戏直通同一个判断，不管接没接实体键盘）。 */
    private val backgroundMotionGame = mutableStateOf(false)
    /** 动态背景的钟只在键盘窗口显示时走。 */
    private val backgroundMotionWindowShown = mutableStateOf(false)
    /** Between onWindowShown and onWindowHidden; the stall watchdog runs only then. */
    private var imeWindowShown = false
    /**
     * 键盘开着按电源键熄屏时系统不会走 onWindowHidden，若仅凭键盘显示状态控制，剪贴板同步重试与相册截图监听
     * 会继续在后台运行。熄屏时按收起暂停，亮屏且键盘仍显示时自动恢复。
     */
    private val screenStateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (!imeWindowShown) return
            val on = when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> true
                Intent.ACTION_SCREEN_OFF -> false
                else -> return
            }
            clipboardSyncBridge?.setKeyboardVisible(on)
            if (::clipboardManager.isInitialized) clipboardManager.images.setKeyboardVisible(on)
        }
    }
    /** onStartInput 留下、等 onStartInputView 再做的引擎准备（键盘收着换应用时不做）。 */
    private var pendingEditorPreparation: PendingEditorPreparation? = null
    /** 游戏直通生效中：键盘不显示，实体按键不经过 CyIME（见 [HardwareGamePassthrough]）。 */
    private val hardwareGamePassthrough: Boolean get() = HardwareGamePassthrough.active(
        uiState.value.hardwareOptions.gamePassthrough, hasHardwareKeyboard,
        hardwareGamePackages.isGame(currentInputEditorInfo?.packageName),
        listed = currentInputEditorInfo?.packageName in uiState.value.hardwareOptions.passthroughApps) && !gameShowExplicit
    /** 最近记下的实体键盘打字应用；换了应用才写一次设置（见 [com.kingzcheung.xime.settings.HardwareKeyboardPreferences.noteLastApp]）。 */
    private var hardwareLastNotedPackage: String? = null
    /**
     * 游戏直通开着时应用显式要键盘（showSoftInput 带 SHOW_EXPLICIT，如启动器自己的「调用输入法」键，#157）：
     * 这一次照常显示键盘、按键照常经过 CyIME；键盘收起或离开输入框后恢复直通。点输入框的普通请求仍不弹。
     */
    private var gameShowExplicit = false
    private val hardwareInputManager by lazy { getSystemService(android.hardware.input.InputManager::class.java) }
    private val hardwareInputListener = object : android.hardware.input.InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refresh()
        override fun onInputDeviceRemoved(deviceId: Int) {
            typedHardwareDeviceIds -= deviceId
            refresh()
        }
        override fun onInputDeviceChanged(deviceId: Int) = refresh()
        private fun refresh() = refreshHardwareKeyboardConnection()
    }

    private fun refreshHardwareKeyboardConnection() {
        val previous = hasHardwareKeyboard
        updateHardwareKeyboardConnection()
        if (previous != hasHardwareKeyboard) {
            applyCompactMode()
            requestHardwareCursorUpdates()
            // 玩游戏途中接上实体键盘：已经弹出的键盘收起，按键交给游戏。
            if (hardwareGamePassthrough && isInputViewShown) requestHideSelf(0)
        }
    }

    /** 这次运行里已经确认过的设备 id：之后每一键不再去查设备。 */
    private val typedHardwareDeviceIds = mutableSetOf<Int>()

    private fun updateHardwareKeyboardConnection() {
        val devices = hardwareInputManager.inputDeviceIds.map(hardwareInputManager::getInputDevice).filterNotNull()
        hardwareKeyboardDisplay = hardwareKeyboardDisplay.withConnection(hasPhysicalTextKeyboard(devices,
            com.kingzcheung.xime.settings.HardwareKeyboardPreferences.typedKeyboards(this)))
    }

    /**
     * 一台只声明了字母键的设备第一次真打出字母、数字或空格：从这一键起算接了实体键盘（屏幕键盘缩成浮条），
     * 记下来，下次一接上就是。车、遥控器、鼠标接收器只发方向、媒体、返回这类键，永远不会走到这里。
     */
    private fun noteTypedHardwareKeyboard(keyCode: Int, event: KeyEvent?) {
        if (event == null || event.deviceId == android.view.KeyCharacterMap.VIRTUAL_KEYBOARD ||
            event.deviceId in typedHardwareDeviceIds || !isTypingKey(keyCode)) return
        val device = event.device ?: return
        if (!isTextKeyboardCandidate(device)) return
        val descriptor = device.descriptor?.takeIf { it.isNotEmpty() } ?: return
        typedHardwareDeviceIds += event.deviceId
        if (descriptor in com.kingzcheung.xime.settings.HardwareKeyboardPreferences.typedKeyboards(this)) return
        com.kingzcheung.xime.settings.HardwareKeyboardPreferences.noteTypedKeyboard(this, descriptor)
        debugLog("Hardware keyboard: first typing key from ${device.name}, counts as a physical keyboard now")
        refreshHardwareKeyboardConnection()
    }
    private val hardwareToolbarPosition = mutableStateOf(HardwareToolbarPosition())
    /** 输入框每次重新唤起键盘时加一，浮条据此重置闲置淡出与剪贴板浮窗。 */
    private val hardwareToolbarShowToken = mutableStateOf(0)
    /** 点击输入框或移动光标时加一，仅唤醒闲置淡出（不关闭已打开的剪贴板浮窗）。 */
    private val hardwareToolbarWakeToken = mutableStateOf(0)
    private var hardwareViewportWidthDp = 0f
    private var hardwareViewportHeightDp = 0f
    internal fun hardwareAssociationLimit(english: Boolean = false): Int {
        if (!uiState.value.isCompact) return PredictionManager.MAX_ASSOCIATION_COUNT + 1
        if (!english && !uiState.value.hardwareOptions.showAssociations) return 0
        return HARDWARE_PAGE_SIZE
    }
    private val hardwareToolbarBounds = mutableStateOf<android.graphics.Rect?>(null)
    /** 语音悬浮条正在拖动或归位：这期间 App 的留空停在拖动前，停稳后再按新位置改一次。 */
    private var voicePillMoving = false
    private var voicePillReserveTop: Int? = null
    private var hardwareCandidateBounds: android.graphics.Rect? = null
    private var hardwarePreeditBounds: android.graphics.Rect? = null
    private var hardwarePopoverBounds: android.graphics.Rect? = null
    private var hardwareVoicePillBounds: android.graphics.Rect? = null
    /** 物理键盘按下翻页键时递增，直接展开候选栏方便选择。 */
    private val hardwareCandidateExpandToken = mutableIntStateOf(0)
    /** 右 Alt 按住说话防误触状态：超过 260ms 且未配合其他键才开麦，松开自动上屏。 */
    private var rightAltVoiceJob: kotlinx.coroutines.Job? = null
    private var rightAltPressed: Boolean = false
    private var rightAltComboUsed: Boolean = false
    private var rightAltVoiceStarted: Boolean = false
    private val glassBlurWindows = mutableMapOf<String, ImeGlassBlurWindow>()
    private val glassSurfaceBounds = mutableMapOf<String, android.graphics.Rect>()
    /** Where [keyboardContainer] sat in the IME window when each of [glassSurfaceBounds] was measured. */
    private val glassSurfaceOrigins = mutableMapOf<String, androidx.compose.ui.unit.IntOffset>()
    internal val editorInputPolicy = EditorSessionInputPolicy()
    private var glassConfig = com.kingzcheung.xime.settings.FrostedGlassConfig()
    private var glassWindowVisible = false
    private var glassSurfaceMode = ""
    /**
     * 固定不透明键盘关闭玻璃时，延后到键盘收起（onWindowHidden）再拆模糊子窗：
     * 模糊子窗位于 IME 窗口下方（mSubLayer=-2）且矩形与键盘完全一致，已被不透明键盘完全遮住；
     * 在键盘仍显示时对附着子窗做 dismiss 或 setBackgroundBlurRadius(0) 都会触发 HyperOS PassBlur 重合成闪白。
     */
    private var deferGlassBlurUntilHidden = false
    // 整块键盘透明度与玻璃材质相乘：模糊窗口随按键一起淡出，而不是始终满强度地糊住宿主。
    private var glassOpacity = 1f
    /** 「柔化顶部边缘」的细条模糊窗口各自的透明度系数（乘在 [glassOpacity] 上）；其他窗口是 1。 */
    private val glassAlphaScale = mutableMapOf<String, Float>()
    /** 「柔化顶部边缘」此刻是否适用（玻璃、固定键盘、顶部直角，见 Compose 里的 SideEffect）。 */
    private var glassTopFeatherOn = false
    /** 生效时固定卡片上沿在窗口里的 y：Compose 的玻璃底色按它渐隐，和下面的细条模糊对齐。 */
    private val glassTopFeatherTop = mutableStateOf<Float?>(null)

    /** The keyboard view's place in the IME window; blur bounds are measured relative to it. */
    private fun glassAnchorOrigin(): androidx.compose.ui.unit.IntOffset? {
        if (!::keyboardContainer.isInitialized || !keyboardContainer.isAttachedToWindow) return null
        val location = IntArray(2)
        keyboardContainer.getLocationInWindow(location)
        return androidx.compose.ui.unit.IntOffset(location[0], location[1])
    }

    /**
     * Blur windows follow measured content bounds; they never determine keyboard geometry.
     * [measuredAt] is [glassAnchorOrigin] when [bounds] was measured (now, for a fresh report).
     */
    private fun updateGlassSurface(name: String, bounds: android.graphics.Rect?,
        measuredAt: androidx.compose.ui.unit.IntOffset? = glassAnchorOrigin()) {
        if (bounds == null || bounds.isEmpty) {
            glassSurfaceBounds.remove(name)
            glassSurfaceOrigins.remove(name)
        } else {
            glassSurfaceBounds[name] = android.graphics.Rect(bounds)
            if (measuredAt == null) glassSurfaceOrigins.remove(name) else glassSurfaceOrigins[name] = measuredAt
        }
        if (deferGlassBlurUntilHidden && !glassConfig.enabled) return
        val surface = glassBlurWindows[name] ?: if (glassConfig.enabled && bounds != null) {
            ImeGlassBlurWindow(this, name, anchorOrigin = { glassAnchorOrigin() }) { window.window?.decorView }
                .also { glassBlurWindows[name] = it }
        } else return
        val density = resources.displayMetrics.density
        // 固定键盘顶边统一为直角，模糊顶角也用直角，避免顶角露缝。
        val squareTop = !uiState.value.isFloatingMode
        surface.configure(glassConfig.enabled, (glassConfig.blurRadiusDp * density).roundToInt(),
            if (name == "navigation" || squareTop && name.startsWith("keyboard")) 0f
            else 16f * density)
        surface.setOpacity(glassOpacity * (glassAlphaScale[name] ?: 1f))
        surface.setRegion(glassSurfaceBounds[name], glassSurfaceOrigins[name])
        surface.setVisible(glassWindowVisible)
    }

    /**
     * 「填满留空处」时固定卡片两侧也是键盘：卡片那块模糊放宽到整宽，和整宽键盘一样只有一块。
     * 原来两侧另开直角模糊、卡片那块按 16dp 圆角，卡片顶角处露出一小块没模糊的应用。
     */
    private fun withFilledSides(card: android.graphics.Rect?): android.graphics.Rect? {
        if (card == null || uiState.value.isFloatingMode || uiState.value.handwritingExpanded ||
            !::keyboardContainer.isInitialized || !SettingsPreferences.isKeyboardBlankFilled(this)) return card
        val width = keyboardContainer.width
        if (width <= 0) return card
        val host = IntArray(2)
        keyboardContainer.getLocationInWindow(host)
        return android.graphics.Rect(minOf(host[0], card.left), card.top, maxOf(host[0] + width, card.right), card.bottom)
    }

    private fun onSplitGapChanged() {
        updateKeyboardGlass()
        if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
    }

    /** 全屏手写时只模糊底部控件区，书写区保持清晰、能看见后面的应用。 */
    private var handwritingGlassControls: android.graphics.Rect? = null
    private var handwritingGlassControlsOrigin: androidx.compose.ui.unit.IntOffset? = null
    /** 全屏手写底下那块按键（含底部留白）在窗口里的位置；导航栏那条照它的宽度接下去，和平时的键盘卡片一样。 */
    private val handwritingFooterCard = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    private val handwritingGlassRegionReporter: (android.graphics.Rect?) -> Unit = { bounds ->
        handwritingFooterCard.value = bounds?.let {
            androidx.compose.ui.geometry.Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat())
        }
        val origin = glassAnchorOrigin()
        if (handwritingGlassControls != bounds || handwritingGlassControlsOrigin != origin) {
            // 全屏手写报给应用的顶线跟着这块按键的顶边走（computeImeInsets）：顶边变了再排一次版，让系统重算。
            val topChanged = handwritingGlassControls?.top != bounds?.top
            handwritingGlassControls = bounds
            if (topChanged && ::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
            handwritingGlassControlsOrigin = origin
            updateKeyboardGlass()
        }
    }

    /** 分体时模糊分三块：上方工具栏整宽，左右两半各一块，中缝保持清晰。 */
    private fun updateKeyboardGlass() {
        val handwriting = uiState.value.handwritingExpanded
        // 语音悬浮条、实体键盘浮条时键盘不在屏幕上：不要键盘那块模糊。原来留着收起前量到的键盘位置，
        // 拖悬浮条、柔化顶边切换等一调到这里就把它放回来，键盘容器在窗口里的位置又变了，整块模糊挪到屏幕最上面，
        // 糊住 App 上半截（用户 11-22 手机截图：开了语音浮窗后上面一大块变模糊）。
        // 悬浮拖动期间隐藏模糊窗口，避免原地残留；停稳/松手后按新坐标刷新。
        val keyboardOffScreen = uiState.value.voiceCollapsed || uiState.value.isCompact ||
            isFloatingVoicePadActive() ||
            (uiState.value.isFloatingMode && floatingDragging)
        val card = withFilledSides(when {
            keyboardOffScreen -> null
            handwriting -> handwritingGlassControls
            else -> keyboardGlassCard
        })
        // All pieces below come from the card's measurement, so they share its anchor origin.
        val origin = if (handwriting) handwritingGlassControlsOrigin else keyboardGlassCardOrigin
        val hole = card?.let { splitKeyboardGap.hole(it.bottom.toFloat()) }
        if (card == null || hole == null) {
            updateTopGlass(card, origin)
            updateGlassSurface("keyboard-left", null)
            updateGlassSurface("keyboard-right", null)
            return
        }
        val top = hole.top.roundToInt().coerceIn(card.top, card.bottom)
        // 两半向上压住工具栏那块的圆角，拼接处不露缺口。
        val halfTop = (top - (16f * resources.displayMetrics.density).roundToInt()).coerceAtLeast(card.top)
        updateTopGlass(android.graphics.Rect(card.left, card.top, card.right, top), origin)
        updateGlassSurface("keyboard-left", android.graphics.Rect(card.left, halfTop, hole.left.roundToInt(), card.bottom), origin)
        updateGlassSurface("keyboard-right", android.graphics.Rect(hole.right.roundToInt(), halfTop, card.right, card.bottom), origin)
    }

    /**
     * 卡片最上面那块模糊。「柔化顶部边缘」开着时上沿 16dp 切成几条细窗口，透明度一级级升到满，
     * 那块整的从这段下面开始；Compose 里的玻璃底色按同一段渐隐（GlassTopFeather.kt）。
     */
    private fun updateTopGlass(rect: android.graphics.Rect?, origin: androidx.compose.ui.unit.IntOffset?) {
        val featherPx = (com.kingzcheung.xime.ui.theme.GLASS_TOP_FEATHER_HEIGHT.value * resources.displayMetrics.density).roundToInt()
        val bands = if (glassTopFeatherOn && rect != null) com.kingzcheung.xime.ui.theme.glassTopFeatherBands(
            rect.left, rect.top, rect.right, rect.bottom, featherPx) else emptyList()
        glassTopFeatherTop.value = if (bands.isEmpty()) null else rect!!.top.toFloat()
        updateGlassSurface("keyboard", if (bands.isEmpty()) rect
            else android.graphics.Rect(rect!!.left, rect.top + featherPx, rect.right, rect.bottom), origin)
        for (i in 0 until com.kingzcheung.xime.ui.theme.GLASS_TOP_FEATHER_STEPS) {
            val name = "keyboard-edge-$i"
            val band = bands.getOrNull(i)
            if (band == null) glassAlphaScale.remove(name) else glassAlphaScale[name] = band.alpha
            if (band != null || glassBlurWindows.containsKey(name) || glassSurfaceBounds.containsKey(name)) {
                updateGlassSurface(name, band?.let { android.graphics.Rect(it.left, it.top, it.right, it.bottom) }, origin)
            }
        }
    }

    private fun updateGlassTopFeather(on: Boolean) {
        if (glassTopFeatherOn == on) return
        glassTopFeatherOn = on
        updateKeyboardGlass()
    }

    /** 当前布局真正以分体显示（偏好开启、屏幕够宽，且是 26 键字母布局）。 */
    internal fun splitKeyboardActive(state: InputUIState): Boolean =
        SettingsPreferences.isSplitKeyboardShown(this) &&
            com.kingzcheung.xime.ui.keyboard.supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode)

    /** 分体且键盘撑满整屏宽（26/14 键两半，以及固定中文九键的数字|九宫格两半）：不覆盖存着的非分体宽度。 */
    internal fun splitFullWidthActive(state: InputUIState, floating: Boolean = state.isFloatingMode): Boolean =
        SettingsPreferences.isSplitKeyboardShown(this) &&
            com.kingzcheung.xime.ui.keyboard.splitsFullWidth(state.currentSchemaId, state.isAsciiMode, floating)

    private fun updateGlassOpacity(opacity: Float) {
        if (glassOpacity == opacity) return
        glassOpacity = opacity
        if (deferGlassBlurUntilHidden && !glassConfig.enabled && opacity < 0.99f) {
            // 键盘转为半透明时下方模糊会透出，立即解除延后并关闭模糊窗。
            deferGlassBlurUntilHidden = false
            (glassSurfaceBounds.keys + glassBlurWindows.keys).toSet().forEach { name ->
                updateGlassSurface(name, glassSurfaceBounds[name], glassSurfaceOrigins[name])
            }
            return
        }
        if (deferGlassBlurUntilHidden && !glassConfig.enabled) return
        glassBlurWindows.forEach { (name, surface) -> surface.setOpacity(opacity * (glassAlphaScale[name] ?: 1f)) }
    }

    private fun updateGlassConfiguration(config: com.kingzcheung.xime.settings.FrostedGlassConfig, mode: String) {
        val wasEnabled = glassConfig.enabled
        val modeChanged = glassSurfaceMode != mode
        glassConfig = config.normalized()
        // 固定键盘与非拖动中的悬浮键盘，只要不透明且非全屏手写，关闭玻璃时都直接延后到收起再拆模糊子窗，
        // 避免键盘显示期间触碰附着模糊子窗导致 HyperOS 重排闪白。
        val canDeferRemoval = !glassConfig.enabled && !modeChanged &&
            (mode == "fixed" || (mode == "floating" && !floatingDragging)) &&
            !uiState.value.handwritingExpanded &&
            glassOpacity >= 0.99f && ::keyboardContainer.isInitialized && keyboardContainer.isAttachedToWindow
        if (glassConfig.enabled) {
            deferGlassBlurUntilHidden = false
        } else if ((wasEnabled || deferGlassBlurUntilHidden) && canDeferRemoval) {
            deferGlassBlurUntilHidden = true
            return
        } else {
            deferGlassBlurUntilHidden = false
        }
        if (modeChanged) {
            glassSurfaceMode = mode
            glassSurfaceBounds.clear()
            glassSurfaceOrigins.clear()
            glassBlurWindows.values.forEach { it.setRegion(null) }
        }
        (glassSurfaceBounds.keys + glassBlurWindows.keys).toSet().forEach { name ->
            updateGlassSurface(name, glassSurfaceBounds[name], glassSurfaceOrigins[name])
        }
    }
    /** 当前输入框是否受限（密码/终端/NO_SUGGESTIONS，见 EditorInfoClassifier）。
     *  主线程写（onStartInput）、key-processing 线程读（英文联想短路），volatile 保证可见性。 */
    @Volatile
    private var editorRestricted: Boolean = false
    /** 秘密输入框（密码/TYPE_NULL）：英文联想与回删替换的统一禁用线 */
    private var editorSecret: Boolean = false
    private var floatingWinX = 100
    private var floatingWinY = 300
    
    internal var isTrackingVoiceButtons = false
    internal var voiceRecordingStarted = false
    private var pendingVoiceAction: (() -> Unit)? = null
    internal var composeViewRef: View? = null
    internal var lastClearedText: String = ""
    internal var lastClearedTextAnchor: ClearedTextAnchor? = null
    internal var lastClearedComposition: ClearedComposition? = null
    /** 空闲态上滑清空掉的整框文字，供下滑撤回原位恢复；与 [lastClearedText]（清掉的编码）互斥。 */
    @Volatile internal var lastClearedDocument: ClearedDocument? = null
    /** 上面两样是从哪个输入框清掉的：下滑撤回只放回同一个框（应用的框清掉的字不能撤回到「新增固定」里）。 */
    internal var lastClearedTarget: InputTarget = InputTarget.Host
    /** 最近一次删除键左右滑删了字、或按住连删了字的那次触摸；比 [lastClearedDocument] 新，撤回手势先放回它。 */
    @Volatile internal var lastSwipeDelete: DeleteUndo? = null
    /** 累积的 partial commit 段列表（多段选词场景下逐段追加，文本+拼音同源，供调频/回滚） */
    internal val t9PartialSegments = mutableListOf<T9PartialSegment>()
    /** 键盘回调引用，用于在 RIME selectCandidate 前同步通知 T9 控制器 */
    internal var keyboardCallbacks: KeyboardCallbacks? = null
    private var keyboardReportsChinese = true
    internal var isChineseMode: Boolean
        get() = keyboardReportsChinese && !uiState.value.isAsciiMode &&
            uiState.value.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE
        set(value) { keyboardReportsChinese = value }
    internal var currentEffectiveKeyboardHeight: Int = 0
    private var clipboardMotionActive: Boolean = false
    private var clipboardFrozenInsetsTopPx: Int? = null
    private var floatingCardBounds: android.graphics.Rect? = null
    private var floatingVoicePadTouchRegions: List<android.graphics.Rect> = emptyList()
    /** 按住语音松手后等待最终识别文本上屏再自动发送回车。 */
    private var pendingVoiceAutoSend: Boolean = false

    internal fun isFloatingVoicePadActive(state: InputUIState = uiState.value): Boolean =
        state.isFloatingVoicePad && !state.isCompact && !state.showKeyboardResize && !settingsPreviewEditor

    /** 统一横竖屏判定口径：优先取真实物理显示像素方向，避免横屏游戏下读写与保存落到不同偏好键。 */
    internal fun isScreenLandscape(): Boolean {
        val dm = resources.displayMetrics
        if (dm.widthPixels > 0 && dm.heightPixels > 0 && dm.widthPixels != dm.heightPixels) {
            return dm.widthPixels > dm.heightPixels
        }
        val config = resources.configuration
        return config.screenWidthDp > config.screenHeightDp
    }

    internal fun setFloatingVoicePadMode(enabled: Boolean) {
        val isLandscape = isScreenLandscape()
        com.kingzcheung.xime.settings.FloatingVoicePadPreferences.setActive(this, isLandscape, enabled)
        if (uiState.value.isFloatingVoicePad == enabled) return
        keyboardViewModel.closeOverlay()
        closeToolPanel()
        closeClipboardSearch(openBoard = false)
        if (!enabled) floatingVoicePadTouchRegions = emptyList()
        uiState.value = uiState.value.copy(
            isFloatingVoicePad = enabled,
            handwritingExpanded = false,
        )
        applyWindowBackground()
        updateKeyboardGlass()
        if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
    }

    internal fun updateFloatingVoicePadTouchRegions(rects: List<android.graphics.Rect>) {
        val copies = rects.filter { !it.isEmpty }.map { android.graphics.Rect(it) }
        if (floatingVoicePadTouchRegions != copies) {
            floatingVoicePadTouchRegions = copies
            if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
        }
    }
    /** 悬浮键盘拖动或调大小期间（关闭玻璃特效时）跳过每帧 requestLayout 与毛玻璃重建，松手后统一刷新。 */
    private var floatingDragging = false
    /** 悬浮卡片外四角角标把手（亮着时）：露在卡片外的部分也要能按到。 */
    private var floatingCornerHandleBounds: List<android.graphics.Rect> = emptyList()
    private var fixedCardBounds: android.graphics.Rect? = null
    /** 固定模式下为上边沿超界贴纸及主窗口顶部透明编码带预留的顶部高度（dp），不计入宿主避让与默认触摸区域。 */
    private var activeStickerOverhangDp: Int = 0
    /** 主窗口内绘制编码区 / 编辑条的状态与触摸区，消除 Popup 冷开动画及 1↔2 行缩放弹跳。 */
    private val dockedPreeditOverlayHost = com.kingzcheung.xime.ui.keyboard.DockedPreeditBandState().also {
        it.onTouchBoundsChanged = {
            if (::keyboardContainer.isInitialized) {
                if (!keyboardContainer.isInLayout) keyboardContainer.requestLayout()
                else keyboardContainer.post { keyboardContainer.requestLayout() }
            }
        }
    }
    /** 屏幕键盘时输入框在屏幕上的范围：弹键盘时向输入框要一次，不常驻监听。窄固定键盘据此判断有没有盖住输入框。 */
    private var softEditorBoundsOnScreen: HardwareCursorAnchor? = null
    private var keyboardGlassCard: android.graphics.Rect? = null
    private var keyboardGlassCardOrigin: androidx.compose.ui.unit.IntOffset? = null
    /** 分体中缝（窗口坐标）：触摸区让给宿主，玻璃模糊也避开它。 */
    internal val splitKeyboardGap = com.kingzcheung.xime.ui.keyboard.SplitKeyboardGap().also {
        it.onChanged = { onSplitGapChanged() }
    }
    internal var currentFloatingCardWidthDp = 0
    internal var currentFloatingCardHeightDp: Int = 0
    /** Base keyboard only: expanded clipboard/tool panels must never seed a resize. */
    internal var currentResolvedKeyboardSize: ProtectedKeyboardSize? = null
    internal var previousSchemaId: String = ""
    
    internal val calculatorEngine = com.kingzcheung.xime.calculator.CalculatorEngine()

    private val _viewModelStore = ViewModelStore()
    override val viewModelStore: ViewModelStore get() = _viewModelStore

    internal val keyboardViewModel: KeyboardViewModel by lazy {
        ViewModelProvider(
            _viewModelStore,
            androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(applicationContext as android.app.Application)
        ).get(KeyboardViewModel::class.java).apply {
            onAutoShiftDismissed = { keyRouter.suppressEnglishAutoCapAtCaret() }
            onReturnedToTextKeyboard = { keyRouter.syncEnglishAutoShift() }
        }
    }

    /** 候选展开页自动收起：候选与联想均空（编码删空）时收起在位展开页，不留空页。
     *  在状态生产端调用（而非依赖 UI 重组观察）——候选变化时键盘区作用域被设计为跳过重组。 */
    internal fun maybeCollapseCandidatePage() {
        if (deleteDragActive.value || !keyboardViewModel.candidatePageExpanded.value) return
        val cs = candidateState.value
        if (cs.candidates.isEmpty() && cs.associationCandidates.isEmpty()) {
            keyboardViewModel.setCandidatePageExpanded(false)
        }
    }

    internal val deleteDragActive = androidx.compose.runtime.mutableStateOf(false)
    private var deleteDragGeneration = 0L

    internal fun beginDeleteDrag(): Long {
        deleteDragGeneration++
        deleteDragActive.value = true
        return deleteDragGeneration
    }

    internal fun finishDeleteDrag(generation: Long) {
        if (!deleteDragActive.value || generation != deleteDragGeneration) return
        if (inputReadiness.ticket() == null) {
            deleteDragActive.value = false
            maybeCollapseCandidatePage()
            return
        }
        keyRouter.postRimeJob("finish_delete_drag") {
            withContext(Dispatchers.Main) {
                if (generation == deleteDragGeneration) {
                    deleteDragActive.value = false
                    maybeCollapseCandidatePage()
                }
            }
        }
    }

    private val expandedCandidateLoader by lazy {
        ExpandedCandidateLoader(serviceScope, keyProcessingDispatcher, rimeEngine::readCandidateBatch)
    }

    private var rawExpandedCandidates: List<com.kingzcheung.xime.rime.RimeCandidate> = emptyList()

    /** Expanded candidates belong to an engine revision and editor session, never display text. */
    internal fun refreshExpandedCandidates() {
        if (uiState.value.isRadicalLookupMode) return
        expandedCandidateLoader.cancel()
        rawExpandedCandidates = emptyList()
        keyboardViewModel.setCandidateStripExtended(false)
        candidateState.value = candidateState.value.copy(
            expandedCandidates = emptyList(),
            expandedCandidateActions = emptyList(),
            expandedCandidatesLoaded = false,
        )
        if (!keyboardViewModel.candidatePageExpanded.value) return
        loadExpandedCandidates()
    }

    /** 收起的候选栏滑到最后几个：把展开列表接在候选栏后面，展开页不打开。 */
    internal fun extendCandidateStrip() {
        if (keyboardViewModel.candidateStripExtended.value) return
        keyboardViewModel.setCandidateStripExtended(true)
        if (!candidateState.value.expandedCandidatesLoaded) loadExpandedCandidates()
    }

    /** 打开「单字」：已读的候选里单字不够（长编码的单字排在几百个词后面）就从已读处接着往后读。 */
    internal fun loadSingleCharacterCandidates() {
        val snapshot = candidateState.value
        if (!keyboardViewModel.singleCharFilter.value || !snapshot.expandedCandidatesLoaded) return
        val base = rawExpandedCandidates.ifEmpty { snapshot.expandedCandidates }
        if (base.size >= ExpandedCandidateLoader.readLimit(base, true)) return
        loadExpandedCandidates(initial = base)
    }

    private fun mergeExpandedWithFirstPageTransform(
        snapshot: CandidateState,
        rawCandidates: List<com.kingzcheung.xime.rime.RimeCandidate>,
    ): Pair<List<com.kingzcheung.xime.rime.RimeCandidate>, List<CandidateAction>> {
        if (snapshot.candidateActions.isEmpty() || snapshot.candidateActions.size != snapshot.candidates.size) {
            return rawCandidates to emptyList()
        }
        val mergedCandidates = ArrayList<com.kingzcheung.xime.rime.RimeCandidate>(rawCandidates.size + snapshot.candidates.size)
        val mergedActions = ArrayList<CandidateAction>(rawCandidates.size + snapshot.candidates.size)
        val usedEngineIndices = HashSet<Int>()
        for (i in snapshot.candidates.indices) {
            val action = snapshot.candidateActions[i]
            val comment = snapshot.candidateComments.getOrNull(i).orEmpty()
            if (!action.isPluginCandidate && action.engineIndex in rawCandidates.indices) {
                usedEngineIndices.add(action.engineIndex)
                val raw = rawCandidates[action.engineIndex]
                mergedCandidates.add(
                    if (raw.text == snapshot.candidates[i]) raw
                    else com.kingzcheung.xime.rime.RimeCandidate(snapshot.candidates[i], comment)
                )
            } else {
                mergedCandidates.add(com.kingzcheung.xime.rime.RimeCandidate(snapshot.candidates[i], comment))
            }
            mergedActions.add(action)
        }
        for (i in rawCandidates.indices) {
            if (usedEngineIndices.add(i)) {
                mergedCandidates.add(rawCandidates[i])
                mergedActions.add(CandidateAction.engine(i))
            }
        }
        return mergedCandidates to mergedActions
    }

    private fun loadExpandedCandidates(initial: List<com.kingzcheung.xime.rime.RimeCandidate> = emptyList()) {
        if (uiState.value.isRadicalLookupMode) return
        val snapshot = candidateState.value
        val session = uiState.value.inputSessionId
        val admission = inputReadiness.ticket() ?: return
        japaneseInputController.displayCandidates(snapshot.inputText)?.let {
            candidateState.value = snapshot.copy(expandedCandidates = it, expandedCandidatesLoaded = true)
            return
        }
        expandedCandidateLoader.load(snapshot.engineRevision, isCurrent = {
            inputReadiness.accepts(admission) && uiState.value.inputSessionId == session &&
                (keyboardViewModel.candidatePageExpanded.value || keyboardViewModel.candidateStripExtended.value) &&
                candidateState.value.engineRevision == snapshot.engineRevision
        }, singleCharacters = { keyboardViewModel.singleCharFilter.value }, initial = initial) { candidates ->
            rawExpandedCandidates = candidates
            val current = candidateState.value
            val (mergedCandidates, mergedActions) = mergeExpandedWithFirstPageTransform(current, candidates)
            candidateState.value = current.copy(
                expandedCandidates = mergedCandidates,
                expandedCandidateActions = mergedActions,
                expandedCandidatesLoaded = true,
            )
        }
    }

    /** 硬件键盘在展开态按 DPAD_DOWN/UP：展开页滚动一屏（经事件流驱动 UI） */
    internal fun expandedPageScroll(direction: Int) {
        keyboardViewModel.requestExpandedPageScroll(direction)
    }
    
    internal val predictionManager: PredictionManager = PredictionManager(
        context = this,
        serviceScope = serviceScope,
        onPredictionResult = { candidates ->
            candidateState.value = candidateState.value.copy(
                associationCandidates = if (isChineseMode && !candidateState.value.isComposing &&
                    candidateState.value.inputText.isEmpty() && canPredictAfter(predictionManager.lastCommittedText)) candidates else emptyList()
            )
        },
        completionLanguage = { uiState.value.let { if (it.isAsciiMode) com.kingzcheung.xime.settings.InputLanguage.ENGLISH else it.inputProfile.language } },
        traditionalBridge = { if (traditionalChineseOutput()) traditionalScriptBridge else null },
    )
    private val traditionalScriptBridge by lazy {
        PredictionManager.ScriptBridge(toSimplified = rimeEngine::toSimplified, toTraditional = rimeEngine::toTraditional)
    }
    
    /** 这次说话写进哪个框：开始说话时焦点在翻译栏、剪贴板搜索这些键盘自己的输入框，就一直写那个框（11-11）。 */
    private val voiceTarget = VoiceTarget(
        focusedInternal = { uiState.value.inputTarget.editText() },
        connectionFor = { box: android.widget.EditText -> schemaController.internalConnectionFor(box) },
        host = { currentInputConnection },
        isInternalActive = { uiState.value.inputTarget.isInternal },
        isEditorAlive = { box -> box.isAttachedToWindow },
    )

    internal fun voiceTargetConnection(): InputConnection? = voiceTarget.connection()

    internal val voiceRecognitionHandler: VoiceRecognitionHandler = VoiceRecognitionHandler(
        context = this,
        onStateChanged = { newState ->
            if (newState.isVoiceMode && newState.voiceSticky && newState.voiceRecognizedText.isNotEmpty() && !voiceTarget.internal) {
                voiceFieldHadText = true
            }
            uiState.value = newState
        },
        getState = { uiState.value },
        getInputConnection = { voiceTarget.connection() },
        onRecordingStopped = { restoreAfterVoiceFinish() },
        onVoiceComplete = {
            val expectedSessionId = uiState.value.inputSessionId
            val expectedConnection = currentInputConnection
            val receipt = voiceRecognitionHandler.consumeLocalWriteReceipt()
            val shouldAutoSend = pendingVoiceAutoSend &&
                receipt != null &&
                receipt.inputSessionId == expectedSessionId &&
                expectedConnection != null &&
                !voiceTarget.internal
            pendingVoiceAutoSend = false
            val action = pendingVoiceAction
            pendingVoiceAction = null
            action?.invoke()

            restoreAfterVoiceFinish()
            if (shouldAutoSend) {
                mainHandler.post {
                    // 发送前再次校验原宿主与会话代次；走 voice_send 单次动作，禁止 500ms 延迟补发导致重复发送。
                    if (currentInputConnection === expectedConnection &&
                        uiState.value.inputSessionId == expectedSessionId &&
                        !uiState.value.inputTarget.isInternal) {
                        schemaController.handleToolbarEditingAction("voice_send")
                    }
                }
            }
        },
        onAmplitudeChanged = { amplitude ->
            voiceAmplitudeState.floatValue = amplitude
        },
        onSpectrumChanged = { spectrum ->
            voiceSpectrumState.value = spectrum
        },
        // 写进键盘自己的框时，应用输入框里没有语音的组合区，也不发到电脑。
        onComposingWritten = { if (!voiceTarget.internal) markInputBoxComposing() },
        remoteTyping = { if (voiceTarget.internal) null else remoteTypingSink() },
        traditionalConverter = { if (traditionalChineseOutput()) rimeEngine::toTraditional else null },
        onSessionStart = { voiceTarget.begin() },
        onBeforeHostVoiceWrite = { ic, text -> consumeSmartPunctuationBeforeVoiceWrite(ic, text) },
        onUncommittedFinalText = { text ->
            if (!keyRouter.hasPendingCandidateCommit) {
                uiState.value = uiState.value.copy(rejectedCommitText = text)
            }
        },
    )

    internal fun retryUncommittedVoiceFinal() {
        if (voiceRecognitionHandler.retryLastUncommittedFinal()) {
            uiState.value = uiState.value.copy(rejectedCommitText = null)
        }
    }

    internal fun cancelUncommittedVoiceFinal() {
        voiceRecognitionHandler.clearLastUncommittedFinal()
        uiState.value = uiState.value.copy(rejectedCommitText = null)
    }

    /** 隔空输入开着、存过电脑时：说完的话发到电脑（RemoteTyping），开始说话时提示一次发到哪。 */
    private fun remoteTypingSink(): ((String) -> Unit)? {
        if (!SettingsPreferences.isSttRemoteTyping(this) || !com.kingzcheung.xime.clipboard.sync.RemoteTyping.available()) return null
        voiceRecognitionHandler.showVoiceNotice("隔空输入：说的话发到" +
            (com.kingzcheung.xime.clipboard.sync.RemoteTyping.knownComputer()?.let { " $it" } ?: "电脑"))
        return { text -> com.kingzcheung.xime.clipboard.sync.RemoteTyping.send(text, ::onRemoteTyped) }
    }

    private fun onRemoteTyped(text: String, result: com.kingzcheung.xime.clipboard.sync.RemoteTypingSender.Result) {
        when {
            result.typed -> Unit
            result.copied -> voiceRecognitionHandler.showVoiceNotice(
                "${result.computer ?: "电脑"} 上当前不是 CJ输入法 输入框，已放到电脑剪贴板，按 Ctrl+V 粘贴")
            else -> {
                // 没发出去的话不能丢：放到手机剪贴板。
                runCatching {
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("CJIME", text))
                }
                voiceRecognitionHandler.showVoiceNotice("没发到电脑：${result.error ?: "连不上电脑"}。这句已复制到手机剪贴板")
            }
        }
    }

    /**
     * 结束语音会话的统一出口：停止预启动并进入收尾——等待引擎最终结果后提交，
     * 超时回退提交部分结果（见 VoiceRecognitionHandler.finishRecognition）。
     * 键盘状态在收尾完成时经 onVoiceComplete → [restoreAfterVoiceFinish] 恢复，
     * 期间语音面板保持"正在识别..."显示，避免用户感知到结果被截断。
     * 幂等：收尾已在进行中时重复调用自动跳过。
     */
    internal fun endVoiceSession(autoSend: Boolean = false) {
        pendingVoiceAutoSend = autoSend
        stopVoicePillResume()
        voiceRecognitionHandler.cancelPreStart()
        voiceRecognitionHandler.finishRecognition()
    }

    /** 按住空格说话上滑取消：停麦，撤掉这次已经写进输入框的字，迟到的识别结果也不再写。 */
    internal fun cancelVoiceSession() {
        pendingVoiceAutoSend = false
        stopVoicePillResume()
        voiceRecognitionHandler.discardSession()
        voiceRecognitionHandler.cancelPreStart()
        restoreAfterVoiceFinish()
    }

    /** 语音会话真正完成（最终结果已提交/超时兜底/出错）后恢复键盘状态。幂等。 */
    internal fun restoreAfterVoiceFinish() {
        if (uiState.value.isVoiceMode && uiState.value.voiceSticky) feedbackManager.playKeySound("voice_end")
        // 兜底：会话结束的任何路径都确保录音已请求停止（幂等，正常松手路径
        // recordingThread 已置空时直接返回）。UI 状态一旦清零，松手停止链就失效，
        // 这里漏一次 stop 麦克风/引擎连接就会一直后台占用。
        voiceRecognitionHandler.stopRecognition()
        keyboardViewModel.exitVoice()
        isTrackingVoiceButtons = false
        voiceRecordingStarted = false
        TerminalEditor.voiceActive = false
        voiceAmplitudeState.floatValue = 0f
        uiState.value = uiState.value.copy(
            isVoiceMode = false,
            voiceSticky = false,
            voiceButtonState = VoiceButtonState(),
            voiceRecognitionState = RecognitionState.IDLE,
            voiceModelLoading = false,
            voiceRecognizedText = "",
            voiceAmplitude = 0f
        )
        voiceStopRequested = false
        voiceFieldHadText = false
        voiceKeyboardDeletionUntilMs = 0L
        voicePillPackage = null
        voicePillAutoResumed.value = false
        // 开车连续语音：悬浮条听写因发送停下、输入框焦点还在，收尾完就接着听。
        if (voicePillRestartInPlace) {
            voicePillRestartInPlace = false
            scheduleVoicePillResume()
        } else {
            suppressVoiceContinuousForSession = false
            if (!voicePillResume.armed && !temporaryVoiceContinuous && uiState.value.spaceVoiceContinuousOverride != null) {
                uiState.value = uiState.value.copy(spaceVoiceContinuousOverride = null)
            }
        }
        // 悬浮条是因为 App 收起键盘才出现的：听写结束就一起收起，回到 App 原来没有键盘的样子。
        if (voicePillAuto) {
            voicePillAuto = false
            if (uiState.value.voiceCollapsed) {
                uiState.value = uiState.value.copy(voiceCollapsed = false)
                requestHideSelf(0)
            }
        }
    }
    
    private var sharedPrefsListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var clipboardCollectorJob: kotlinx.coroutines.Job? = null
    /**
     * 候选栏最近一次读到的剪贴板内容（文字、图片、验证码）。同一输入框收起再弹出时，
     * 内容和这份一样就不再把胶囊放回来（用户已经打过字或收起过它），复制了新的才显示。
     */
    private var clipboardBarSeen: Triple<List<com.kingzcheung.xime.clipboard.ClipboardItem>, Any?, String?>? = null
    
    internal val feedbackManager = FeedbackManager(this)

    internal val keyRouter = ImeKeyRouter(this)

    internal val sessionController = ImeSessionController(this)

    internal val schemaController = ImeSchemaController(this)

    internal val japaneseInputController = JapaneseInputController(this)

    internal val textCommit = ImeTextCommit(this)
    
    private val inlineSuggestionManager = if (AndroidPlatform.inlineSuggestions) {
        InlineSuggestionManager(this)
    } else null
    
    private fun loadDarkModePreference() {
        currentResolvedKeyboardSize = null
        if (uiState.value.showKeyboardResize) {
            // 编辑事务的几何不从偏好回灌；确认写完后统一恢复普通读取。
            uiState.value = uiState.value.copy(
                darkMode = SettingsPreferences.getEffectiveDarkMode(this),
                themeId = SettingsPreferences.getKeyboardTheme(this),
                toolbarButtons = SettingsPreferences.getToolbarButtons(this),
                menuButtons = SettingsPreferences.getMenuButtons(this),
                isSttEnabled = SettingsPreferences.isSttEnabled(this),
            )
            return
        }
        val isLandscape = isScreenLandscape()
        val isFloatingMode = if (uiState.value.showKeyboardResize) uiState.value.isFloatingMode
            else SettingsPreferences.isFloatingMode(this, isLandscape)
        val isFloatingVoicePad = if (uiState.value.showKeyboardResize) uiState.value.isFloatingVoicePad
            else com.kingzcheung.xime.settings.FloatingVoicePadPreferences.isActive(this, isLandscape)
        if (!isFloatingVoicePad) floatingVoicePadTouchRegions = emptyList()
        val loadedX = SettingsPreferences.getFloatingOffsetX(this, isLandscape)
        val loadedY = SettingsPreferences.getFloatingOffsetY(this, isLandscape, suggestedBottomDp())
        val screenW = resources.configuration.screenWidthDp
        val screenH = resources.configuration.screenHeightDp
        // 悬浮窗口的坐标宿主使用物理可见高度，而不是 configuration.screenHeightDp。
        // 后者在 IME 已显示时可能已经被宿主窗口/系统栏裁过，再拿它限制悬浮卡片会导致顶部直接被截掉。
        val physicalScreenDp = (resources.displayMetrics.heightPixels / resources.displayMetrics.density).roundToInt()
        val statusBarDp = tryGetStatusBarHeightDp(this, window.window)
        val effectiveH = if (isFloatingMode) (physicalScreenDp - statusBarDp).coerceAtLeast(1) else screenH

        val savedWidth = SettingsPreferences.getFloatingWidthDp(this, isLandscape)
        val bottomPadding = SettingsPreferences.getKeyboardBottomPaddingDp(this)
        val fixedWidth = SettingsPreferences.getFixedWidthDp(this, isLandscape)
        val fixedOffset = SettingsPreferences.getFixedOffsetX(this, isLandscape)
        KeyboardHeightProfiles.migrateLegacy(this, isLandscape, effectiveH)
        // 新版第一次启动时只做一次：把 1.14.26–1.14.27 规则留下的越界/偏高固定高度改回 1.14.25 的默认值。
        KeyboardHeightProfiles.normalizeFixedHeightsOnce(this)
        val kbH = KeyboardHeightProfiles.selected(this, isFloatingMode, isLandscape, effectiveH)
        val minY = if (isFloatingMode) floatingMinimumBottomDp() else 0
        // Position limits must use the same automatic/manual size as rendering.
        // Old percentage heights incorrectly moved otherwise valid floating positions on reload.
        val displaySize = resolveKeyboardSize(screenW, effectiveH, minY, uiState.value.copy(
            isFloatingMode = isFloatingMode, floatingWidthDp = savedWidth,
            fixedWidthDp = fixedWidth, keyboardBottomPaddingDp = bottomPadding,
        ))
        val halfMargin = maxOf(0, (screenW - displaySize.width) / 2)
        val cardH = displaySize.height + (if (isFloatingMode) resources.configuration.floatingFooterHeightDp else 0)
        val maxY = maxOf(minY, effectiveH - cardH)
        // 转着的卡片按旋转后的规则限位（顶部条在屏内即可）；当前屏放不下这个角度就先摆正显示，不改保存值。
        val savedRotation = SettingsPreferences.getFloatingRotation(this, isLandscape)
        val rotatedBounds = com.kingzcheung.xime.ui.keyboard.floatingRotatedOffsetBounds(screenW.toFloat(),
            effectiveH.toFloat(), displaySize.width.toFloat(), cardH.toFloat(), savedRotation, minY.toFloat(), footerDp = resources.configuration.floatingFooterHeightDp)
            .takeIf { isFloatingMode && com.kingzcheung.xime.ui.keyboard.isFloatingRotated(savedRotation) && it.feasible }
        val clampedX = rotatedBounds?.clampX(loadedX.toFloat())?.roundToInt() ?: loadedX.coerceIn(-halfMargin, halfMargin)
        val clampedY = rotatedBounds?.clampY(loadedY.toFloat())?.roundToInt() ?: loadedY.coerceIn(minY, maxY)
        // 越界只在当前视口中夹紧，不让一次配置/主题刷新改写另一个方向的保存位置。
        uiState.value = uiState.value.copy(
            darkMode = SettingsPreferences.getEffectiveDarkMode(this),
            themeId = SettingsPreferences.getKeyboardTheme(this),
            isSttEnabled = SettingsPreferences.isSttEnabled(this@XimeInputMethodService),
            keyboardHeightDp = kbH,
            keyboardBottomPaddingDp = bottomPadding,
            // 调节中保留正在预览的透明度；平时读当前模式（固定/悬浮）自己存的那份。
            keyboardOpacity = if (uiState.value.showKeyboardResize) uiState.value.keyboardOpacity
                else SettingsPreferences.getKeyboardOpacity(this, isFloatingMode, isLandscape),
            toolbarButtons = SettingsPreferences.getToolbarButtons(this),
            menuButtons = SettingsPreferences.getMenuButtons(this),
            isFloatingMode = isFloatingMode,
            isFloatingVoicePad = isFloatingVoicePad,
            floatingOffsetX = clampedX,
            floatingOffsetY = clampedY,
            floatingRotation = if (rotatedBounds != null) savedRotation else 0f,
            floatingWidthDp = savedWidth,
            fixedWidthDp = fixedWidth,
            fixedOffsetX = fixedOffset,
        )
    }
    
    private fun registerSharedPrefsListener() {
        val prefs = SettingsPreferences.getPrefsPublic(this)
        privacy.loadManual(SettingsPreferences.isIncognito(this))
        privacy.loadLockWordOrder(SettingsPreferences.isLockWordOrder(this))
        rimeEngine.doublePinyinKeysPreedit = com.kingzcheung.xime.settings.SpellingPatches.doublePinyinRawPreedit(this)
        rimeEngine.strokeGlyphPreedit = com.kingzcheung.xime.settings.SpellingPatches.strokeGlyphPreedit(this)
        sharedPrefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key?.startsWith(com.kingzcheung.xime.settings.HardwareKeyboardPreferences.PREFIX) == true) {
                uiState.value = uiState.value.copy(hardwareOptions = com.kingzcheung.xime.settings.HardwareKeyboardPreferences.read(this))
            }
            // 底部留白、调低按横竖屏分开存（键名带方向后缀），哪个方向的改了都重新量。
            if (key == SettingsPreferences.KEY_EDGE_TO_EDGE_KEYBOARD ||
                key == SettingsPreferences.KEY_KEYBOARD_BOTTOM_POSITION ||
                SettingsPreferences.isBottomCalibrationKey(key)) {
                val decor = window.window?.decorView
                refreshKeyboardBottomPadding()
                updateKeyboardBottomInsets(decor?.rootWindowInsets)
                decor?.requestApplyInsets()
            }
            when (key) {
                SettingsPreferences.KEY_INPUT_TEXT_LOCATION -> syncInlinePinyinLocation()
                RimeConfigHelper.DEPLOYMENT_REVISION, com.kingzcheung.xime.settings.LanguagePreferences.KEY -> {
                    val languagesOnly = key == com.kingzcheung.xime.settings.LanguagePreferences.KEY
                    // 进共享日志：键盘用着用着突然「正在加载词库」，看是哪项设置变化引起的重新准备。
                    FileLogger.w(TAG, "initRimeEngine requested by $key")
                    val pending = rimeInitializationJob
                    if (pending?.isActive == true) {
                        pending.invokeOnCompletion { serviceScope.launch { initRimeEngine(languagesOnly) } }
                    } else initRimeEngine(languagesOnly)
                }
                com.kingzcheung.xime.settings.LanguagePreferences.SCHEMAS_READY_KEY -> sessionController.updateSchemaName()
                com.kingzcheung.xime.settings.InputModes.ORDER_KEY -> {
                    uiState.value = uiState.value.copy(schemas =
                        com.kingzcheung.xime.settings.InputModes.ordered(this@XimeInputMethodService, uiState.value.schemas))
                }
                com.kingzcheung.xime.settings.CustomKeyboardLayouts.REVISION -> schemaController.applyCustomLayouts()
                com.kingzcheung.xime.settings.SpellingPatches.REVISION -> schemaController.applySpellingPatches()
                // 九键双拼的显示在引擎显示层换，下一次按键就用新设置；26 键随 REVISION 重新部署。
                com.kingzcheung.xime.settings.SpellingPatches.DOUBLE_PINYIN_RAW_PREEDIT_KEY -> {
                    rimeEngine.doublePinyinKeysPreedit = com.kingzcheung.xime.settings.SpellingPatches.doublePinyinRawPreedit(this)
                }
                // 笔画编码显示：没对上候选的那段在引擎显示层换，下一次按键就用新设置；对上候选的那段随 REVISION 重新部署。
                com.kingzcheung.xime.settings.SpellingPatches.STROKE_GLYPH_PREEDIT_KEY -> {
                    rimeEngine.strokeGlyphPreedit = com.kingzcheung.xime.settings.SpellingPatches.strokeGlyphPreedit(this)
                }
                // Saved custom phrases: an open session re-reads them only when its schema is selected again.
                // Not tied to an editor: the keyboard may be hidden while phrases are edited in settings.
                com.kingzcheung.xime.settings.PersonalDictManager.CUSTOM_PHRASE_REVISION -> inputCommands.submit {
                    if (!rimeEngine.reloadQueuedSchema()) return@submit
                    t9PartialSegments.clear()
                    withContext(Dispatchers.Main) { updateUI() }
                }
                SettingsPreferences.KEY_INCOGNITO -> {
                    val wasPrivate = com.kingzcheung.xime.settings.IncognitoState.active
                    privacy.setManual(SettingsPreferences.isIncognito(this))
                    if (!wasPrivate && com.kingzcheung.xime.settings.IncognitoState.active) {
                        voiceRecognitionHandler.endInputSession()
                    }
                }
                SettingsPreferences.KEY_LOCK_WORD_ORDER -> {
                    privacy.setLockWordOrder(SettingsPreferences.isLockWordOrder(this))
                }
                // 候选开关（繁体输出、表情、时间日期、符号名、希腊字母、生僻字、日文汉字、韩文汉字、粤语字、中英混输）：工具栏、菜单按钮或设置页一改就写进引擎，
                // 正在打的拼音当场按新设置出候选，不用等下一个字母键（以前关了繁体直接点候选或空格，上屏的还是繁体）。
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CANDIDATE_EMOJI_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.DATETIME_CANDIDATES_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.SYMBOL_NAMES_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.GREEK_LETTERS_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CYLM_LONG_ALTERNATIVE_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.RARE_CHARACTERS_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.JAPANESE_KANJI_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.KOREAN_HANJA_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CANTONESE_CHARACTERS_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.MIXED_INPUT_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_ENGLISH_CANDIDATES_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.DOUBLE_PINYIN_DIRECT_AUX_KEY,
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.FULL_PINYIN_DIRECT_AUX_KEY,
                com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_KEY,
                com.kingzcheung.xime.settings.CustomAuxCodeManager.PREF_KEY,
                "neighbor_correction",
                com.kingzcheung.xime.settings.SpellingPatches.Typo.TRANSPOSITION.key,
                com.kingzcheung.xime.settings.SpellingPatches.Typo.EXTRA.key,
                com.kingzcheung.xime.settings.SpellingPatches.Typo.OMISSION.key -> {
                    com.kingzcheung.xime.rime.AuxCodeComments.prepare(this@XimeInputMethodService)
                    sessionController.markCandidateOptionsDirty()
                    inputCommands.submit {
                        if (sessionController.applyCandidateOptions(persist = true)) withContext(Dispatchers.Main) { updateUI() }
                    }
                }
                SettingsPreferences.KEY_SHOW_CANDIDATE_COMMENTS,
                SettingsPreferences.KEY_CANDIDATE_COMMENT_MODE,
                SettingsPreferences.KEY_CANDIDATE_COMMENT_CONTENT -> {
                    com.kingzcheung.xime.gloss.CandidateGlossary.prepare(this@XimeInputMethodService)
                    com.kingzcheung.xime.rime.AuxCodeComments.prepare(this@XimeInputMethodService)
                }
                SettingsPreferences.KEY_KEY_SHAPE -> {
                    com.kingzcheung.xime.ui.theme.KeyShapes.current = SettingsPreferences.getKeyShape(this@XimeInputMethodService)
                }
                SettingsPreferences.KEY_FILL_KEYBOARD_BLANK -> updateKeyboardGlass()
                SettingsPreferences.KEY_VISUAL_STYLE, SettingsPreferences.KEY_ROUNDED_KEYBOARD_BOTTOM,
                "dark_mode", "keyboard_theme", "show_bottom_buttons", "keyboard_height_dp", "keyboard_height_dp_landscape", "keyboard_bottom_padding_dp", "keyboard_opacity",
                "keyboard_opacity_landscape", "floating_keyboard_opacity", "floating_keyboard_opacity_landscape" -> {
                    com.kingzcheung.xime.ui.theme.VisualStyles.current = SettingsPreferences.getVisualStyle(this@XimeInputMethodService)
                    loadDarkModePreference()
                    applyWindowBackground()
                }
                "floating_mode", "floating_mode_landscape", "floating_width_dp", "floating_width_dp_landscape",
                KeyboardHeightProfiles.FLOATING_HEIGHT, KeyboardHeightProfiles.FLOATING_HEIGHT_LANDSCAPE -> {
                    loadDarkModePreference()
                    applyWindowBackground()
                }
                com.kingzcheung.xime.ui.settings.SponsorSupportPreferences.KEY_MONTHLY_REPORT_DISMISSED_YM,
                com.kingzcheung.xime.ui.settings.SponsorSupportPreferences.KEY_DEBUG_FORCE_TOOLBAR_ALERT,
                com.kingzcheung.xime.stats.TypingStats.PREF_ENABLED -> {
                    refreshToolbarSettingsAlert()
                }
                "stt_enabled" -> {
                    uiState.value = uiState.value.copy(isSttEnabled = SettingsPreferences.isSttEnabled(this@XimeInputMethodService))
                }
                SettingsPreferences.KEY_SMART_PREDICTION_ENABLED -> onPredictionSettingChanged()
                SettingsPreferences.KEY_CLIPBOARD_SYNC_ENABLED -> updateClipboardSync()
                SettingsPreferences.KEY_CLIPBOARD_SYNC_PLUGIN_ID -> {
                    if (com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged === clipboardRelayStateListener) {
            com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged = null
        }
        stopClipboardSync()
                    updateClipboardSync()
                }
                // 拉取间隔在建同步时定下，改了就重建；电脑同步不用这两个设置，不必重连。
                SettingsPreferences.KEY_CLIPBOARD_SYNC_PULL_INTERVAL_S, SettingsPreferences.KEY_CLIPBOARD_SYNC_KEEP_PULLING -> {
                    if (clipboardSyncBridge != null &&
                        clipboardSyncBridge?.pluginId != com.kingzcheung.xime.clipboard.sync.WindowsDevices.ID) {
                        if (com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged === clipboardRelayStateListener) {
            com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged = null
        }
        stopClipboardSync()
                        updateClipboardSync()
                    }
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(sharedPrefsListener)
    }

    /** 设置驱动：智能联想开启时加载联想表，关闭时卸载。 */
    private fun onPredictionSettingChanged() {
        val enabled = SettingsPreferences.isSmartPredictionEnabled(this)
        if (enabled) {
            serviceScope.launch(Dispatchers.IO) {
                com.kingzcheung.xime.association.AssociationManager.initialize(this@XimeInputMethodService)
            }
        } else {
            com.kingzcheung.xime.association.AssociationManager.release()
        }
    }
    
    private fun saveDarkModePreference(mode: Int) {
        SettingsPreferences.setDarkMode(this, mode)
        uiState.value = uiState.value.copy(darkMode = mode)
    }
    
    fun toggleDarkMode() {
        val currentMode = uiState.value.darkMode
        val newMode = when (currentMode) {
            DARK_MODE_LIGHT -> DARK_MODE_DARK
            DARK_MODE_DARK -> DARK_MODE_LIGHT
            else -> { // DARK_MODE_SYSTEM: 切换到当前系统主题的反面
                if (isDarkTheme()) DARK_MODE_LIGHT else DARK_MODE_DARK
            }
        }
        saveDarkModePreference(newMode)
    }
    
    fun isDarkTheme(): Boolean {
        com.kingzcheung.xime.ui.theme.VisualStyles.current.dark?.let { return it }
        return when (uiState.value.darkMode) {
            DARK_MODE_DARK -> true
            DARK_MODE_SYSTEM -> {
                val nightModeFlags = resources.configuration.uiMode and
                        android.content.res.Configuration.UI_MODE_NIGHT_MASK
                nightModeFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
            else -> false
        }
    }

    override fun onCreate() {
        super.onCreate()
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                screenStateReceiver,
                android.content.IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                },
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        // 恢复上次停放位置；首次无记录且开启「候选跟随光标」（非底部通栏）时直接以分体悬浮态启动，
        // 避免初次打开贴底合体、一拖动突然分裂的割裂体验。
        val initHwOpts = com.kingzcheung.xime.settings.HardwareKeyboardPreferences.read(this)
        hardwareToolbarPosition.value =
            com.kingzcheung.xime.settings.HardwareKeyboardPreferences.readToolbarPosition(this)
                ?: if (initHwOpts.followCursor) {
                    HardwareToolbarPosition(0.85f, 0.85f)
                } else {
                    HardwareToolbarPosition(0.5f, if (initHwOpts.dockAtEdge) 1f else 0.35f)
                }
        if (BuildConfig.DEV_TOOLS) EnterProbe.service = java.lang.ref.WeakReference(this)
        com.kingzcheung.xime.stats.TypingStats.init(this)
        com.kingzcheung.xime.ui.keyboard.HandwritingGlassRegion.reporter = handwritingGlassRegionReporter
        com.kingzcheung.xime.ui.keyboard.CursorLineMetrics.requester = cursorLineRequester
        com.kingzcheung.xime.ui.keyboard.ImeHighRefresh.apply = highRefreshVote
        // 键盘开着换到九键（14 键、注音）：补读新方案的词组模型，不等头几键读盘。
        rimeEngine.onSchemaSwitched = schemaSwitchPrefetch
        // 记录与打字速度有关的本机状态（用户词库体积、可选模型、内存余量），只记数量不记内容。
        serviceScope.launch(Dispatchers.IO) {
            delay(5_000)
            runCatching { FileLogger.w("InputInventory", InputInventory.describe(this@XimeInputMethodService)) }
        }
        // 安装包不是作者签名的就提示一次（每个进程一次）；读签名放后台，不拖慢键盘启动。
        serviceScope.launch {
            val integrity = withContext(Dispatchers.IO) {
                com.kingzcheung.xime.security.InstallIntegrity.check(this@XimeInputMethodService)
            }
            if (integrity == com.kingzcheung.xime.security.InstallIntegrity.Result.FOREIGN) {
                Toast.makeText(this@XimeInputMethodService, "CJ输入法 不是官方安装包，可能被人改过，请从官方下载页重装", Toast.LENGTH_LONG).show()
            }
        }
        // 允许 IME 窗口绘制到摄像头挖孔/刘海区域（横屏时背景覆盖全屏）
        window.window?.attributes?.layoutInDisplayCutoutMode =
            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        savedStateRegistryController.performRestore(null)
        window.window?.decorView?.setViewTreeLifecycleOwner(this)
        window.window?.decorView?.setViewTreeSavedStateRegistryOwner(this)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        
        
        FileLogger.init(this)
        // processAgeMs near 0: the process was started for this keyboard (killed while hidden, a cold load).
        // A large value: only the service was recreated, and the resident engine needs no reload.
        FileLogger.w(TAG, "XimeInputMethodService created processAgeMs=" +
            (android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()) +
            " engineResident=${RimeEngine.isInitialized()}" +
            // 非 0：手机「应用双开/分身/工作资料」里的输入法，是另一份数据、另一套词库编译。
            " user=${android.os.Process.myUid() / 100_000}")
        hardwareInputManager.registerInputDeviceListener(hardwareInputListener, mainHandler)
        FileLogger.i(
            TAG,
            "Device: ${AndroidPlatform.deviceLabel}, ${AndroidPlatform.versionLabel}, " +
                "screen=${resources.displayMetrics.widthPixels}x${resources.displayMetrics.heightPixels}@${resources.displayMetrics.density}"
        )
        // 这台设备按系统版本走哪些路（AndroidPlatform）；用户报问题时对照日志看，不再猜版本差异。
        FileLogger.i(TAG, "Platform: ${AndroidPlatform.summary()}")
        
        feedbackManager.initialize()
        
        loadDarkModePreference()
        registerSharedPrefsListener()
        
        serviceScope.launch {
            SchemaManager.enabledSchemasChanged.collect {
                if (inputReadiness.ticket() != null) sessionController.updateSchemaName()
            }
        }
        // 设置页给正在用的语言换了方案或布局：键盘开着就马上换（用户 11-20）。刚启用的方案要先部署，
        // 部署时键盘没准备好，等好了再换，最多等 60 秒；键盘收着不换，下次弹出读存好的当前方案。
        serviceScope.launch {
            com.kingzcheung.xime.settings.ImeSchemaRequests.picked.collectLatest { id ->
                kotlinx.coroutines.withTimeoutOrNull(60_000L) {
                    while (inputReadiness.ticket() == null) kotlinx.coroutines.delay(200L)
                } ?: return@collectLatest
                if (isInputViewShown && com.kingzcheung.xime.settings.ImeSchemaRequests.needsSwitch(id, uiState.value.currentSchemaId, uiState.value.isAsciiMode))
                    schemaController.switchSchema(id, stayInHandwriting = false, quiet = true)
            }
        }
        // 部署做完：失败就告诉等着的方案为什么换不上；没叫键盘重新准备时直接换上（用户 11-23）。
        serviceScope.launch {
            com.kingzcheung.xime.rime.SchemaChangeApplier.finished.collect { schemaController.deploymentFinished(it) }
        }
        initRimeEngine()
        
        serviceScope.launch(Dispatchers.IO) {
            try {
                initClipboardManager()
                initAssociationEngine()
                initSpeechRecognition()

                withContext(Dispatchers.Main) {
                    FileLogger.i(TAG, "Service initialization completed")
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Initialization failed: ${e.message}")
            }
        }
    }
    
    private fun initSpeechRecognition() {
        voiceRecognitionHandler.initialize()
        serviceScope.launch {
            androidx.compose.runtime.snapshotFlow { uiState.value.voiceKeyboardLanguages }.collect {
                voiceRecognitionHandler.onInputLanguageChanged()
            }
        }
    }
    
    private fun initAssociationEngine() {
        predictionManager.initialize()
    }
    
    
    private fun getPredictionFromPlugin(contextText: String, afterWholeWord: Boolean, chained: Boolean = false) {
        if (!isChineseMode || !canPredictAfter(contextText)) return
        predictionManager.getPrediction(contextText, afterWholeWord, chained)
    }

    /** 中文输出字形：拼音、双拼、仓颉、注音都跟「繁体输出」这一个开关。 */
    internal fun traditionalChineseOutput(): Boolean =
        SettingsPreferences.getPrefsPublic(this)
            .getBoolean(com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY, false)
    
    private var rimeInitializationJob: kotlinx.coroutines.Job? = null
    private var rimeInitConsecutiveFailures = 0

    /** [languagesOnly]：设置里只改了启用的语言。方案已部署好时静默刷新语言列表，不弹「正在准备」遮罩；
     * 真要部署（新开的语言带方案）时由 prepareAutomatically 报出在准备哪种语言。 */
    private fun initRimeEngine(languagesOnly: Boolean = false) {
        if (rimeInitializationJob?.isActive == true) return
        val quiet = (languagesOnly || RimeConfigHelper.isReadyInProcess(this)) &&
            RimeEngine.isInitialized() && SettingsPreferences.isDeploymentDone(this)
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val engineResident = RimeEngine.isInitialized()
        // 上一个服务已经把方案切好的会话（换输入法再切回、系统重建服务）：之后没部署、没换会话就不再重切。
        val liveSchemaGeneration = rimeEngine.liveSchemaGeneration()
        inputReadiness.deployment(true)
        Log.d(TAG, "initRimeEngine: Starting initialization...")
        
        // Parsing all layout YAMLs can take seconds on first launch. Keep the service
        // main thread responsive; the existing loading overlay gates input until the
        // configVersion publication and engine initialization have both completed.
        if (!quiet) uiState.value = uiState.value.copy(isDeploying = true, deploymentMessage = "正在加载键盘配置...")
        
        rimeInitializationJob = serviceScope.launch(Dispatchers.IO) {
            try {
                KeysConfigHelper.loadConfig(this@XimeInputMethodService)

                RimeEngine.setDeploymentCallback { isDeploying, message ->
                    // A native "finished" callback only means nativeInitialize returned.
                    // Deployment and schema restoration still have to finish before typing.
                    if (isDeploying) notifyDeploymentStatus(true, message)
                }

                if (!quiet) notifyDeploymentStatus(true, "正在准备词库，首次使用需要稍候...")
                RimeConfigHelper.prepareAutomatically(this@XimeInputMethodService) { notifyDeploymentStatus(true, it) }
                check(rimeEngine.ensureSession(180_000L)) { "输入会话未就绪" }

                withContext(Dispatchers.Main) {
                    val availableSchemas = rimeEngine.getAvailableSchemas()
                    val storedSchema = SettingsPreferences.getCurrentSchema(this@XimeInputMethodService)
                    val selectableSchemas = selectableWithStored(storedSchema, availableSchemas.toList(),
                        { SchemaManager.getEnabledSchemas(this@XimeInputMethodService) }, ::isHandwritingSchema,
                        { SchemaManager.isSchemaCompiled(this@XimeInputMethodService, it) })
                    val savedSchema = com.kingzcheung.xime.settings.LanguagePreferences.nativeSchema(
                        storedSchema, selectableSchemas,
                        com.kingzcheung.xime.settings.LanguagePreferences.enabled(this@XimeInputMethodService))
                    if (savedSchema != storedSchema) SettingsPreferences.setCurrentSchema(this@XimeInputMethodService, savedSchema)
                    val currentSchema = rimeEngine.getCurrentSchema()
                    Log.d(TAG, "initRimeEngine: currentSchema=$currentSchema, savedSchema=$savedSchema, availableSchemas=${availableSchemas.joinToString()}")
                    
                    when {
                        isHandwritingSchema(savedSchema) -> {
                            // 手写方案：不要调 rimeEngine.switchSchema（Rime 没有手写引擎），
                            // 也不要覆盖 savedSchema（由 onStartInput 恢复 UI）
                            Log.d(TAG, "initRimeEngine: savedSchema is handwriting, keeping current Rime schema")
                            // UI 布局恢复：冷启动时第一次 onStartInput 先于引擎初始化完成，
                            // RimeEngine.isInitialized()=false 会跳过 handwriting UI 恢复，
                            // 此处必须补切，否则第一次弹出键盘停留在默认全键盘
                            val hwDir = com.kingzcheung.xime.model.ModelStorage.getModelDir(
                                this@XimeInputMethodService, "ochwpro"
                            )
                            com.kingzcheung.xime.model.ModelStorage.migrateLegacyForModel(
                                this@XimeInputMethodService, "ochwpro"
                            )
                            val modelOk = java.io.File(hwDir, "ochwpro.onnx").exists() &&
                                java.io.File(hwDir, "char_index.json").exists()
                            if (modelOk) {
                                val page = keyboardViewModel.page.value
                                val alreadyHandwriting = page is com.kingzcheung.xime.keyboard.KeyboardPage.Main &&
                                    page.type == com.kingzcheung.xime.keyboard.MainType.HANDWRITING
                                if (!alreadyHandwriting) {
                                    keyboardViewModel.switchMain(com.kingzcheung.xime.keyboard.MainType.HANDWRITING)
                                }
                                // 手写模型按"用键盘时加载"管理：不在此预载，
                                // HandwritingKeyboardLayout 创建时（LaunchedEffect）负责加载
                            } else {
                                FileLogger.w(TAG, "initRimeEngine: handwriting model missing, keep full keyboard")
                                android.widget.Toast.makeText(
                                    this@XimeInputMethodService,
                                    "请先下载手写模型",
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                        savedSchema in availableSchemas && savedSchema == currentSchema && liveSchemaGeneration != null &&
                            rimeEngine.liveSchemaGeneration() == liveSchemaGeneration -> {
                            // 会话还是上次完整切好方案的那个（期间没部署、没新建会话）：重切同一方案只会重建翻译器和词典，
                            // 内存紧时要 20 多秒，键盘一直显示「正在加载词库」（平板 11-05..11-08，用户 11-09）。
                            withContext(Dispatchers.IO) { schemaController.applyPageSizeSetting(savedSchema) }
                            FileLogger.w(TAG, "initRimeEngine: kept live schema $savedSchema")
                        }
                        savedSchema in availableSchemas || SchemaManager.isSchemaCompiled(this@XimeInputMethodService, savedSchema) ||
                            availableSchemas.isNotEmpty() -> {
                            val preferred = when {
                                savedSchema in availableSchemas -> savedSchema
                                SchemaManager.isSchemaCompiled(this@XimeInputMethodService, savedSchema) -> savedSchema
                                else -> availableSchemas.first()
                            }
                            Log.d(TAG, "initRimeEngine: Activating schema (preferred=$preferred, saved=$savedSchema)")
                            val activated = withContext(Dispatchers.IO) {
                                RimeInitRecoveryPolicy.switchWithFallback(preferred, availableSchemas.toList()) { candidate ->
                                    schemaController.applyPageSizeSetting(candidate)
                                    rimeEngine.switchSchema(candidate)
                                } ?: error("输入方案加载失败")
                            }
                            if (activated != savedSchema) {
                                FileLogger.w(TAG, "initRimeEngine: schema '$savedSchema' unavailable/failed, fell back to '$activated'")
                                SettingsPreferences.setCurrentSchema(this@XimeInputMethodService, activated)
                            }
                        }
                    }
                    
                    sessionController.updateSchemaName()
                    // onStartInput 在部署进行中会跳过 schema 切换与选项恢复，
                    // 部署完成后这里补齐 UI 状态，保证键盘可用
                    withContext(Dispatchers.IO) { sessionController.restorePersistedSchemaOptions() }
                    val ascii = editorInputPolicy.engineAsciiOverride() ?: rimeEngine.isAsciiMode()
                    uiState.value = uiState.value.copy(isAsciiMode = ascii)
                    keyboardViewModel.dispatch(com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(
                        ascii, rimeEngine.getCurrentSchema()))
                    updateUI()
                    rimeInitConsecutiveFailures = 0
                    inputReadiness.completeStartup()
                    uiState.value = uiState.value.copy(isDeploying = false, deploymentMessage = "")
                    // 部署期间点了还没编译好的方案：现在换上（用户 11-23）。
                    schemaController.resumePendingSwitch()
                    // Focus may have changed while native initialization was suspended.
                    // Queue the current field's preparation before accepting its first key.
                    currentInputEditorInfo?.let {
                        EditorInputPreparation(this@XimeInputMethodService).schedule(false,
                            EditorInfoClassifier.isNumberEditor(it))
                    }
                    FileLogger.w(TAG, "initRimeEngine: ready in ${android.os.SystemClock.elapsedRealtime() - startedAt} ms " +
                        "engineResident=$engineResident")
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                FileLogger.e(TAG, "initRimeEngine: Failed to initialize Rime engine (failures=$rimeInitConsecutiveFailures)", e)
                when (val decision = RimeInitRecoveryPolicy.decideOnFailure(rimeInitConsecutiveFailures, e.message ?: e.javaClass.simpleName)) {
                    is RimeInitRecoveryPolicy.RetryDecision.Retry -> {
                        rimeInitConsecutiveFailures = decision.attempt
                        if (decision.forceRedeployRepair) {
                            runCatching { SettingsPreferences.setDeploymentDone(this@XimeInputMethodService, false) }
                        }
                        notifyDeploymentStatus(true, decision.statusMessage)
                        delay(decision.delayMs)
                        withContext(Dispatchers.Main) { rimeInitializationJob = null; initRimeEngine() }
                    }
                    is RimeInitRecoveryPolicy.RetryDecision.Halt -> {
                        notifyDeploymentStatus(true, decision.statusMessage)
                        withContext(Dispatchers.Main) { rimeInitializationJob = null }
                    }
                }
            }
        }
        
        // Watchdog reports timeout without permitting input against an unready engine.
        // withTimeout cannot cancel native JNI calls; if rimeEngine.initialize() hangs
        // in librime, the IO coroutine would block forever. This watchdog ensures the
        // user gets an explicit error; keyboard dismissal remains available.
        // 首次编译最多等 120s + ensureSession 60s + 10s 缓冲
        val attempt = rimeInitializationJob
        serviceScope.launch(Dispatchers.Main) {
            delay(190_000L)
            if (rimeInitializationJob === attempt && attempt?.isActive == true && uiState.value.isDeploying) {
                FileLogger.w(TAG, "initRimeEngine: Watchdog triggered - native init appears stuck, keeping input blocked")
                uiState.value = uiState.value.copy(
                    isDeploying = true,
                    deploymentMessage = "准备时间较长，仍在后台处理中，可先切换输入法"
                )
            }
        }
    }
    
    internal fun notifyDeploymentStatus(isDeploying: Boolean, message: String) {
        inputReadiness.deployment(isDeploying)
        serviceScope.launch(Dispatchers.Main) {
            uiState.value = uiState.value.copy(
                isDeploying = inputReadiness.ticket() == null,
                deploymentMessage = message
            )
        }
    }
    
    private fun initClipboardManager() {
        Log.d(TAG, "initClipboardManager: Starting initialization...")
        try {
            clipboardManager = ClipboardManager.getInstance(this)
            clipboardItemsState.value = clipboardManager.clipboardItems.value
            quickSendItemsState.value = clipboardManager.quickSendItems.value

            serviceScope.launch {
                clipboardManager.clipboardItems.collect { items ->
                    clipboardItemsState.value = items
                }
            }
            serviceScope.launch {
                clipboardManager.quickSendItems.collect { items ->
                    quickSendItemsState.value = items
                    // 固定剪贴板不对插件开放：连条数变化也不投递 quick_send_changed 事件。
                }
            }
            serviceScope.launch {
                com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.initialize(this@XimeInputMethodService)
                com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged = clipboardRelayStateListener
                startClipboardSyncIfEnabled()
                PluginManager.pluginInstancesFlow.collect {
                    updateClipboardSync()
                    refreshToolbarPluginButtons()
                    closeToolPanelIfPluginGone()
                }
            }
            Log.d(TAG, "initClipboardManager: Clipboard manager initialized successfully")
        } catch (e: Exception) {
            FileLogger.e(TAG, "initClipboardManager: Failed to initialize clipboard manager", e)
        }
    }

    private fun startClipboardSyncIfEnabled() {
        if (clipboardSyncBridge != null) return
        try {
            if (!SettingsPreferences.isClipboardSyncEnabled(this)) {
                Log.d(TAG, "Clipboard sync disabled in settings")
                return
            }
            val enabled = ExtensionManager.getEnabledClipboardSyncPlugins(this)
            if (enabled.isEmpty()) return
            val preferredId = SettingsPreferences.getClipboardSyncPluginId(this)
            val selected = enabled.firstOrNull { it.first == preferredId } ?: enabled.first()
            val nativeWindows = selected.first == com.kingzcheung.xime.clipboard.sync.WindowsDevices.ID
            // 能力声明校验：未声明同步协议的插件不启动（manifest.capabilities.clipboard_sync.protocols）
            val syncCapabilities = ExtensionManager.getAllInstalledPlugins()
                .firstOrNull { it.id == selected.first }
                ?.capabilities?.clipboardSync
            if (!nativeWindows && syncCapabilities?.protocols.isNullOrEmpty()) {
                FileLogger.w(TAG, "Clipboard sync plugin ${selected.first} 未声明同步协议，拒绝启动")
                return
            }
            val plugin = selected.second
            val bridge = ClipboardSyncBridge(
                this,
                clipboardManager,
                plugin,
                pluginId = selected.first,
                foregroundPollIntervalMs = if (nativeWindows) 2000 else syncCapabilities?.foregroundPollIntervalMs ?: 0,
                maxTextBytes = if (nativeWindows) 65536 else syncCapabilities?.maxTextBytes ?: 0,
                pullIntervalMs = SettingsPreferences.getClipboardSyncPullIntervalS(this) * 1_000L,
                keepPulling = SettingsPreferences.isClipboardSyncKeepPulling(this),
            )
            // 启动到一半出错时不留下半开的同步：以前它留在这里，看着开着却不收不发，之后也不会再重建。
            try { bridge.start() } catch (e: Exception) { bridge.release(); throw e }
            clipboardSyncBridge = bridge
            // 电脑同步只在键盘显示时找电脑、查连接：键盘正显示时下一行立刻连上，收起时不在后台跑。
            bridge.setKeyboardVisible(isInputViewShown)
            uiState.value = uiState.value.copy(clipboardSyncEnabled = true)
            FileLogger.w(TAG, "Clipboard sync started: ${selected.first}")
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to start clipboard sync", e)
        }
    }

    private fun stopClipboardSync() {
        if (clipboardSyncBridge?.pluginId == com.kingzcheung.xime.clipboard.sync.WindowsDevices.ID) {
            com.kingzcheung.xime.clipboard.sync.WindowsDevices.stopIfUnused()
        }
        clipboardSyncBridge?.release()
        clipboardSyncBridge = null
        uiState.value = uiState.value.copy(clipboardSyncEnabled = false)
    }

    /** 剪贴板同步设置或插件状态变化时调用，按条件动态启停。 */
    private fun updateClipboardSync() {
        if (!::clipboardManager.isInitialized) return
        if (clipboardSyncBridge == null) {
            startClipboardSyncIfEnabled()
            return
        }
        if (
            !SettingsPreferences.isClipboardSyncEnabled(this) ||
            ExtensionManager.getEnabledClipboardSyncPlugins(this).isEmpty()
        ) {
            if (com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged === clipboardRelayStateListener) {
            com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged = null
        }
        stopClipboardSync()
            return
        }
        // 当前 bridge 使用的插件与偏好选中的插件不一致时，重启切换到偏好插件
        val enabled = ExtensionManager.getEnabledClipboardSyncPlugins(this)
        val preferredId = SettingsPreferences.getClipboardSyncPluginId(this)
        val shouldUse = (if (preferredId.isNotEmpty()) {
            enabled.firstOrNull { it.first == preferredId }
        } else null) ?: enabled.first()
        if (shouldUse.first != clipboardSyncBridge?.pluginId ||
            !clipboardSyncBridge!!.usesPlugin(shouldUse.second)) {
            if (com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged === clipboardRelayStateListener) {
            com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged = null
        }
        stopClipboardSync()
            startClipboardSyncIfEnabled()
        }
    }

    /**
     * 刷新已启用插件声明的工具栏按钮到 uiState（插件启用/加载/卸载变化时调用）。
     * 两层显示控制的第一层：只有启用插件的按钮进入候选池；toolbar_buttons 偏好决定最终显示。
     */
    private fun refreshToolbarPluginButtons() {
        serviceScope.launch(Dispatchers.IO) {
            val buttons = ExtensionManager.getAllInstalledPlugins()
                .filter { SettingsPreferences.isPluginEnabled(this@XimeInputMethodService, it.id) }
                .flatMap { info ->
                    info.toolbarButtons.map { btn ->
                        ToolbarButtonItem.Plugin(
                            id = btn.id,
                            label = btn.label.ifBlank { btn.id },
                            icon = ExtensionManager.extractToolbarButtonIcon(
                                this@XimeInputMethodService, info.id, info, btn.icon
                            ) ?: ExtensionManager.extractPluginManifestIcon(this@XimeInputMethodService, info),
                            pluginId = info.id,
                            action = btn.action,
                        )
                    }
                }
            // 已经装好、按钮还在「不使用」里的（2026-11-02 之前装的）也放进菜单一次
            val autoPlaced = buttons.filter { com.kingzcheung.xime.settings.XimeIndexSource.mayAutoPlaceButtons(it.pluginId) }
            val menu = if (SettingsPreferences.placeNewPluginButtons(this@XimeInputMethodService, autoPlaced.map { it.id }))
                SettingsPreferences.getMenuButtons(this@XimeInputMethodService) else null
            withContext(Dispatchers.Main) {
                uiState.value = uiState.value.copy(toolbarPluginButtons = buttons)
                if (menu != null) uiState.value = uiState.value.copy(menuButtons = menu)
            }
        }
    }

    /** 工具面板会话与请求代际管理器（统一收敛面板 epoch、请求取消、宿主连接与选区绑定）。 */
    internal val toolPanelSession = ToolPanelSession()

    /** 翻译栏这类 live 面板（manifest `display: live`）：停手后生成，结果写进输入框。 */
    internal val liveToolBar by lazy { LiveToolBar(this) }

    /** 打开面板时的输入框还在：面板结果才能写进去。 */
    internal fun toolPanelEditorStillCurrent(): Boolean {
        val binding = toolPanelSession.hostBinding ?: return false
        val admission = binding.admission ?: return false
        return inputReadiness.accepts(admission) && uiState.value.inputSessionId == binding.inputSessionId
    }

    /**
     * 切换至工具面板/搜索/表单等内部面板前的统一输入态清理：
     * 主线程仅在确认宿主存在内联组合区时立即清理（避免污染上下文读取且不碰选区），
     * Rime/T9/队列未完成按键一律走 FIFO 输入队列串行清空，绝不在主线程 tryLock 静默跳过。
     */
    internal fun clearCompositionForPanelSwitch() {
        if (inlineComposition.active) endComposingInputBox()
        val pending = candidateState.value
        val hasPending = pending.isComposing ||
            pending.inputText.isNotEmpty() ||
            pending.pendingEnglishText.isNotEmpty() ||
            pending.preeditText.isNotEmpty() ||
            pending.associationCandidates.isNotEmpty() ||
            t9PartialSegments.isNotEmpty() ||
            inputCommands.hasPendingCommands
        if (hasPending) {
            keyRouter.dropCompositionForTargetChange()
        }
    }

    /**
     * 插件工具栏按钮 action=open_panel 的宿主入口：打开该插件的通用面板。
     * 记录选区、按优先级收集上下文预填、向插件取初始面板状态并渲染。
     *
     * [sourceText]：面板的原文用这段字（剪贴板长按「翻译」），不取选区、输入框和剪贴板；点结果插到光标处，
     * 不替换输入框里原有的字。[startAction]：面板打开后自动点这个动作（如 `mode:translate`）。
     */
    internal fun openToolPanel(pluginId: String, sourceText: String? = null, startAction: String? = null) {
        closeQuickSend()
        // 翻译栏开着又点了插件按钮：已经写进输入框的译文先定下来
        if (uiState.value.toolPanelDisplay == ToolResult.LIVE.name) liveToolBar.close()
        // 打开面板前通过输入 FIFO 队列清理宿主未上屏组合与排队按键，避免主线程锁竞争跳过或 T9 分段残留。
        clearCompositionForPanelSwitch()
        var selection = if (sourceText != null) null else readCurrentSelection()
        val admission = inputReadiness.ticket()
        val display = ExtensionManager.getAllInstalledPlugins()
            .firstOrNull { it.id == pluginId }?.capabilities?.tool?.display
        val live = display == ToolResult.LIVE
        // AI 改写这类插件（manifest `context: field`）：没选字就改整个输入框，点结果时替换整框，不拿剪贴板。
        val wholeField = ExtensionManager.getAllInstalledPlugins()
            .firstOrNull { it.id == pluginId }?.capabilities?.tool?.wholeField == true
        // 翻译栏从空栏开始，译文写在光标处，不拿选区、剪贴板
        if (live) selection = null
        val contextText = when {
            live -> ""
            sourceText != null -> sourceText
            wholeField && selection == null ->
                readWholeField()?.let { (text, range) -> selection = range; text } ?: ""
            else -> collectToolPanelContext()
        }
        val pluginName = ExtensionManager.getAllInstalledPlugins()
            .firstOrNull { it.id == pluginId }?.name ?: pluginId
        if (live) liveToolBar.reset()
        // 打开翻译栏：键盘回到打字界面，不停在菜单、符号、剪贴板这些页上。
        if (live) {
            // 菜单里再打开的页（菜单 → 剪贴板）一层层退回去，最多退几层，防止页面不变时死循环
            repeat(4) {
                if (keyboardViewModel.page.value is com.kingzcheung.xime.keyboard.KeyboardPage.Overlay) keyboardViewModel.closeOverlay()
            }
        }
        val openToken = toolPanelSession.open(
            pluginId = pluginId,
            binding = ToolPanelHostBinding(
                admission = admission,
                inputSessionId = uiState.value.inputSessionId,
                connection = currentInputConnection,
                selection = selection,
            ),
        )
        uiState.value = uiState.value.copy(
            toolPanelVisible = true,
            toolPanelInputFocused = display != ToolResult.PASSIVE,
            toolPanelPluginId = pluginId,
            toolPanelTitle = pluginName,
            toolPanelPrefillText = contextText,
            toolPanelItems = emptyList(),
            toolPanelDisplay = display?.name,
            toolPanelUiNodes = null,
            toolPanelLoading = false,
            toolPanelRequestEpoch = openToken.panelEpoch,
            enterKeyText = when (display) {
                ToolResult.PASSIVE -> "发送"
                ToolResult.LIVE -> "完成"
                else -> "生成"
            },
        )
        syncInputTargetGeneration()
        if (display == ToolResult.PASSIVE) {
            // 纯展示面板与表情/符号同级：Overlay 全屏覆盖键盘，不撑高候选栏上方区域
            keyboardViewModel.showOverlay(OverlayRoute.ToolPanel)
        } else {
            ToolPanelEditTextHolder.editText?.let { et ->
                et.setText(contextText)
                et.setSelection(contextText.length)
            }
        }
        // 插件的初始面板状态在串行 pluginLane 中取，入通道前再次复核令牌，防止旧调用覆盖新面板共享插件原文。
        val initJob = serviceScope.launch(toolPanelSession.pluginLane) {
            if (!toolPanelSession.isCurrent(openToken)) return@launch
            val pluginState = runCatching {
                (ExtensionManager.getPluginById(pluginId) as? ToolPlugin)?.getPanelState(contextText)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (!toolPanelSession.isCurrent(openToken) || !uiState.value.toolPanelVisible) return@withContext
                if (pluginState == null) {
                    if (uiState.value.toolPanelLoading) uiState.value = uiState.value.copy(toolPanelLoading = false)
                    return@withContext
                }
                // 只在用户还没改过预填时换成插件给的预填（面板会把输入框改回 toolPanelPrefillText）。
                val editor = ToolPanelEditTextHolder.editText
                val untouched = editor == null || editor.text?.toString() == contextText
                val prefill = pluginState.inputText.takeIf { it.isNotBlank() && untouched } ?: uiState.value.toolPanelPrefillText
                uiState.value = uiState.value.copy(
                    toolPanelPrefillText = prefill,
                    toolPanelItems = pluginState.items,
                    toolPanelUiNodes = pluginState.ui,
                    // LIVE 翻译栏以空输入开启，其加载态完全由 LiveToolBar 掌控，绝不继承上次未结束流的残留 loading=true。
                    toolPanelLoading = if (display == ToolResult.LIVE) false else pluginState.loading,
                )
                if (display != ToolResult.PASSIVE && untouched && editor != null && prefill != contextText) {
                    editor.setText(prefill)
                    editor.setSelection(prefill.length)
                }
                startAction?.let { dispatchToolPanelAction(it) }
            }
        }
        toolPanelSession.attachJob(openToken, initJob)
    }

    /**
     * 剪贴板长按「翻译」用的插件：装着并开着的 AI 改写（它的「翻译」动作，用户自己的接口）。
     * 没有就返回 null，长按菜单里不显示「翻译」。横屏、悬浮也能开（矮屏幕用一行的面板，见 toolPanelCompact）。
     */
    internal fun clipboardTranslatePluginId(): String? = CLIPBOARD_TRANSLATE_PLUGIN_ID.takeIf { id ->
        SettingsPreferences.isPluginEnabled(this, id) &&
            ExtensionManager.getAllInstalledPlugins().any { it.id == id }
    }

    /** 剪贴板长按「翻译」：打开 AI 改写，原文是这条记录，自动翻译；点译文插到光标处。 */
    internal fun translateClipboardText(text: String) {
        val pluginId = clipboardTranslatePluginId() ?: return
        if (text.isBlank()) return
        openToolPanel(pluginId, sourceText = text, startAction = "mode:translate")
    }

    /**
     * passive 纯展示面板的 action 点击：通知插件（onPanelAction）后单次重拉
     * getPanelState 刷新 ui 节点（action 改变数据后面板立即反映）。
     * 先置 loading 再执行：同步生成（插件 onPanelAction 阻塞返回）期间面板显示加载态。
     */
    internal fun dispatchToolPanelAction(actionId: String) {
        val pluginId = uiState.value.toolPanelPluginId
        if (actionId == TOOL_PANEL_SETTINGS_ACTION) {
            // 宿主保留的动作：面板里的「设置」直接进这个插件的设置页
            closeToolPanel()
            try {
                startActivity(com.kingzcheung.xime.MainActivity.buildPluginSettingsIntent(this, pluginId))
            } catch (e: Exception) {
                FileLogger.e(TAG, "Failed to open plugin settings", e)
            }
            return
        }
        if (actionId == TOOL_PANEL_EDIT_ACTION) {
            // 面板里点了可改的原文：收起面板，在键盘上方打开输入栏改字，回车交回插件（11-03「输入框不合格」）。
            val text = uiState.value.toolPanelUiNodes?.firstOrNull { it.key == TOOL_PANEL_EDIT_ACTION }?.value.orEmpty()
            keyboardViewModel.closeOverlay()
            uiState.value = uiState.value.copy(
                toolPanelDisplay = TOOL_PANEL_EDITING_DISPLAY,
                toolPanelInputFocused = true,
                toolPanelPrefillText = text,
                enterKeyText = "完成",
            )
            syncInputTargetGeneration()
            ToolPanelEditTextHolder.editText?.let { et ->
                et.setText(text)
                et.setSelection(text.length)
            }
            return
        }
        if (!uiState.value.toolPanelVisible || pluginId.isBlank() || toolPanelSession.pluginId != pluginId) return
        uiState.value = uiState.value.copy(toolPanelLoading = true)
        toolPanelSession.startRequest { token ->
            serviceScope.launch(toolPanelSession.pluginLane) {
                if (!toolPanelSession.isCurrent(token)) return@launch
                val plugin = ExtensionManager.getPluginById(pluginId) as? ToolPlugin
                // runCatching：插件缺失或异常（Lua 超时/中毒）时均切回主线程清除 loading，防止界面假死
                val state = if (plugin != null) {
                    runCatching {
                        plugin.onPanelAction(actionId)
                        plugin.getPanelState("")
                    }.getOrNull()
                } else {
                    null
                }
                withContext(Dispatchers.Main) {
                    if (toolPanelSession.isCurrent(token) && uiState.value.toolPanelVisible) {
                        uiState.value = uiState.value.copy(
                            toolPanelUiNodes = state?.ui ?: uiState.value.toolPanelUiNodes,
                            toolPanelItems = state?.items ?: uiState.value.toolPanelItems,
                            toolPanelLoading = state?.loading ?: false,
                        )
                        // 翻译栏换了目标语言：栏里的字按新设置重新生成
                        if (state != null && uiState.value.toolPanelDisplay == ToolResult.LIVE.name) liveToolBar.retranslate()
                    }
                }
            }
        }
    }

    /** 改完原文按回车：把字交给插件（onPanelInput），回到全屏面板并刷新。 */
    private fun finishToolPanelEdit() {
        val pluginId = uiState.value.toolPanelPluginId
        if (!uiState.value.toolPanelVisible || pluginId.isBlank() || toolPanelSession.pluginId != pluginId) return
        val text = ToolPanelEditTextHolder.editText?.text?.toString() ?: uiState.value.toolPanelPrefillText
        uiState.value = uiState.value.copy(
            toolPanelDisplay = ToolResult.PASSIVE.name,
            toolPanelInputFocused = false,
            toolPanelLoading = true,
            enterKeyText = "发送",
        )
        syncInputTargetGeneration()
        keyboardViewModel.showOverlay(OverlayRoute.ToolPanel)
        toolPanelSession.startRequest { token ->
            serviceScope.launch(toolPanelSession.pluginLane) {
                if (!toolPanelSession.isCurrent(token)) return@launch
                val plugin = ExtensionManager.getPluginById(pluginId) as? ToolPlugin
                val state = if (plugin != null) {
                    runCatching {
                        plugin.onPanelInput(text)
                        plugin.getPanelState("")
                    }.getOrNull()
                } else {
                    null
                }
                withContext(Dispatchers.Main) {
                    if (toolPanelSession.isCurrent(token) && uiState.value.toolPanelVisible) {
                        uiState.value = uiState.value.copy(
                            toolPanelUiNodes = state?.ui ?: uiState.value.toolPanelUiNodes,
                            toolPanelItems = state?.items ?: uiState.value.toolPanelItems,
                            toolPanelLoading = state?.loading ?: false,
                        )
                    }
                }
            }
        }
    }

    /**
     * Opens the clipboard search bar above the keyboard. It types through the tool-panel input
     * channel; the engine is incognito meanwhile, so nothing typed into search is learned.
     */
    internal fun openClipboardSearch() {
        if (uiState.value.toolPanelVisible) closeToolPanel()
        // One keyboard editor at a time: an open edit form would take the chosen candidates, and
        // closing it later reopened the board under the search (two clipboards, user 10-23).
        closeQuickSend()
        clearCompositionForPanelSwitch()
        keyboardViewModel.closeOverlay()
        // Its own flag: a new input field (restartInput, rotation) rewrites sensitiveEditor, and
        // restoring a saved copy of it on close once let a password field learn.
        val wasPrivate = com.kingzcheung.xime.settings.IncognitoState.active
        privacy.setClipboardSearch(true)
        if (!wasPrivate && com.kingzcheung.xime.settings.IncognitoState.active) {
            voiceRecognitionHandler.endInputSession()
        }
        clipboardManager.boardQuery.value = ""
        clipboardMotionActive = false
        clipboardFrozenInsetsTopPx = null
        clipboardExpandedBeforeSearch = uiState.value.clipboardImagesExpanded
        uiState.value = uiState.value.copy(
            clipboardSearchVisible = true,
            clipboardImagesExpanded = false,
            toolPanelInputFocused = true,
            enterKeyText = "完成",
        )
        syncInputTargetGeneration()
        fitClipboardSearchOnShortScreen()
    }

    /** 记录进入剪贴板搜索前的展开状态；返回剪贴板时原样恢复，避免完成/关闭后突然回缩。 */
    private var clipboardExpandedBeforeSearch = false

    /** Search replaced the keyboard's mode and opacity on a short screen; put back when it closes. */
    private var clipboardSearchFloated = false

    /**
     * When even the one-row search bar leaves no row of results (a short landscape screen or a very
     * tall keyboard), search runs in the floating keyboard at its smallest height, a little see-through
     * (user, 2026-10-22). Nothing is saved: closing search puts the keyboard back.
     */
    internal fun fitClipboardSearchOnShortScreen() {
        val state = uiState.value
        if (state.isCompact || state.showKeyboardResize) return
        val density = resources.displayMetrics.density
        val bottom = (if (state.isFloatingMode) 0 else state.keyboardBottomPaddingDp) +
            keyboardBottomSpaceDp(state)
        val available = resources.configuration.screenHeightDp - bottom
        if (!com.kingzcheung.xime.ui.keyboard.clipboardSearchNeedsFloating(state.keyboardHeightDp, available)) return
        val landscape = resources.configuration.screenWidthDp > resources.configuration.screenHeightDp
        val hostHeight = ((resources.displayMetrics.heightPixels / density).roundToInt() -
            tryGetStatusBarHeightDp(this, window.window)).coerceAtLeast(1)
        clipboardSearchFloated = true
        uiState.value = state.copy(
            clipboardSearchFloatingHeightDp = com.kingzcheung.xime.ui.keyboard.floatingStoredHeightBounds(hostHeight, landscape).first)
        restoreKeyboardDisplayMode(true, persist = false)
        // 临时浮起只在这次显示里压低透明度，不写设置；收回时按模式重新读存着的值。
        uiState.value = uiState.value.copy(keyboardOpacity = minOf(state.keyboardOpacity,
            com.kingzcheung.xime.ui.keyboard.CLIPBOARD_SEARCH_FLOATING_OPACITY))
    }

    private fun restoreDisplayAfterClipboardSearch() {
        if (!clipboardSearchFloated) return
        clipboardSearchFloated = false
        uiState.value = uiState.value.copy(clipboardSearchFloatingHeightDp = 0)
        // The saved mode and opacity of the current orientation: after a rotation the old ones no longer apply.
        val landscape = resources.configuration.screenWidthDp > resources.configuration.screenHeightDp
        restoreKeyboardDisplayMode(SettingsPreferences.isFloatingMode(this, landscape), persist = false)
    }

    internal fun closeClipboardSearch(openBoard: Boolean, keepQuery: Boolean = false) {
        if (!uiState.value.clipboardSearchVisible) return
        stopVoiceForClosedEditor(ToolPanelEditTextHolder.editText)
        val favoriteStore = if (applicationContext != null) com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.getInstance(this) else null
        val returnToFavorites = openBoard && favoriteStore?.isSearchInFavorites() == true
        if (!keepQuery) {
            clipboardManager.boardQuery.value = ""
            favoriteStore?.setSearchInFavorites(false)
        }
        if (!openBoard) {
            favoriteStore?.setSearchInFavorites(false)
        }
        clearCompositionForPanelSwitch()
        val restoreExpanded = openBoard && clipboardExpandedBeforeSearch
        clipboardExpandedBeforeSearch = false
        uiState.value = uiState.value.copy(
            clipboardSearchVisible = false,
            toolPanelInputFocused = false,
            clipboardImagesExpanded = if (openBoard) restoreExpanded else false,
            enterKeyText = editorEnterKeyText(),
        )
        ToolPanelEditTextHolder.editText = null
        syncInputTargetGeneration()
        privacy.setClipboardSearch(false)
        restoreDisplayAfterClipboardSearch()
        if (openBoard) keyboardViewModel.showOverlay(OverlayRoute.Clipboard(0, favorites = returnToFavorites))
    }

    /** Enter in the search bar: the keyboard goes away and the clipboard keeps showing the matches. */
    internal fun submitClipboardSearch() {
        clipboardManager.boardQuery.value = ToolPanelEditTextHolder.editText?.let { et ->
            ToolPanelEditTextHolder.clearInlineComposing(et)
            ToolPanelEditTextHolder.committedText(et).trim()
        }.orEmpty()
        closeClipboardSearch(openBoard = true, keepQuery = true)
    }

    /** A result goes through the normal clipboard paste, so a fixed record stays private. */
    internal fun selectClipboardSearchResult(text: String) {
        feedbackManager.clipboardCommitFeedback(composeViewRef)
        // "Close after paste" off: back to the clipboard still showing these matches, to paste more.
        val stay = !com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(this)
        closeClipboardSearch(openBoard = stay, keepQuery = stay)
        textCommit.selectClipboardItem(text)
    }

    /** 搜索结果里点击「拆字」：搜索期间底层处于 Main 页（Overlay 已收起），不能用仅在 Overlay 态生效的 pushOverlay；同时保持展开态高度不回缩。 */
    internal fun openSplitFromClipboardSearch(text: String) {
        val returnToFavorites = if (applicationContext != null) {
            com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.getInstance(this).isSearchInFavorites()
        } else false
        closeClipboardSearch(openBoard = false, keepQuery = true)
        uiState.value = uiState.value.copy(clipboardImagesExpanded = true)
        keyboardViewModel.showOverlay(
            OverlayRoute.SplitWords(text),
            initialBackStack = listOf(OverlayRoute.Clipboard(0, favorites = returnToFavorites)),
        )
    }

    /** 正对着键盘自己的框（翻译栏、剪贴板搜索、快捷表单）说话或等待迟到 final 时把框关了：无条件终止会话并锁定目标为 null，绝不回落宿主。 */
    internal fun stopVoiceForClosedEditor(box: android.widget.EditText?) {
        if (box == null) return
        val wasTargetingBox = voiceTarget.editor === box
        if (wasTargetingBox) {
            voiceRecognitionHandler.endInputSession()
            if (uiState.value.isVoiceMode || voiceRecordingStarted) {
                restoreAfterVoiceFinish()
            }
            voiceTarget.clearIf(box)
        }
    }

    /**
     * 翻译栏开着时打字去哪个框：true 栏里，false 应用输入框（栏留着不抢）。点栏进栏，点应用输入框回应用。
     * 换框时没打完的拼音、联想、T9 分段与排队按键统一走输入队列收掉，候选上屏、编码、删除都跟着去同一个框。
     */
    internal fun setLiveBarFocus(focused: Boolean) {
        val state = uiState.value
        if (!state.toolPanelVisible || state.toolPanelDisplay != ToolResult.LIVE.name ||
            state.toolPanelInputFocused == focused) return
        clearCompositionForPanelSwitch()
        uiState.value = uiState.value.copy(
            toolPanelInputFocused = focused,
            enterKeyText = if (focused) "完成" else editorEnterKeyText(),
        )
        syncInputTargetGeneration()
        if (focused) liveToolBar.enter() else liveToolBar.leave()
    }

    /**
     * 工具栏长按插件按钮弹出的列表：插件 ui 里 style = "quick" 的选择（翻译的目标语言）。
     * 面板开着就用面板现在的节点，不和翻译栏的请求同时去问插件；没开才在后台问一次。
     */
    internal suspend fun toolPanelQuickOptions(pluginId: String): com.kingzcheung.xime.keyboard.PressMenuOptions? {
        val state = uiState.value
        val nodes = if (state.toolPanelVisible && state.toolPanelPluginId == pluginId) state.toolPanelUiNodes
        else withContext(toolPanelSession.pluginLane) {
            // 统一进入单线程 pluginLane 并二次复核：避免松手后快速打开同插件时 getPanelState("") 晚到清空新面板共享原文。
            val current = uiState.value
            if (current.toolPanelVisible && current.toolPanelPluginId == pluginId) {
                current.toolPanelUiNodes
            } else {
                runCatching { (ExtensionManager.getPluginById(pluginId) as? ToolPlugin)?.getPanelState("") }.getOrNull()?.ui
            }
        }
        return toolPanelQuickNode(nodes)
    }

    /** 长按列表里选了一项：翻译栏开着就直接换，没开就打开翻译栏再换。 */
    internal fun toolPanelQuickSelect(pluginId: String, key: String, option: String) {
        val action = toolPanelSelectAction(key, option)
        val state = uiState.value
        if (state.toolPanelVisible && state.toolPanelPluginId == pluginId) dispatchToolPanelAction(action)
        else openToolPanel(pluginId, startAction = action)
    }

    /** 应用输入框里一个字都没有（读不到当作有字）。 */
    private fun hostFieldEmpty(): Boolean = runCatching {
        val ic = currentInputConnection ?: return@runCatching false
        ic.getTextBeforeCursor(1, 0)?.isEmpty() == true && ic.getTextAfterCursor(1, 0)?.isEmpty() == true
    }.getOrDefault(false)

    /** 用户点了应用的输入框（框架只对会报点击的输入框调用）：翻译栏开着就把输入还给应用。 */
    @Deprecated("Deprecated in Java")
    override fun onViewClicked(focusChanged: Boolean) {
        @Suppress("DEPRECATION")
        super.onViewClicked(focusChanged)
        setLiveBarFocus(false)
    }

    internal fun closeToolPanel() {
        stopVoiceForClosedEditor(ToolPanelEditTextHolder.editText)
        if (uiState.value.toolPanelVisible) {
            clearCompositionForPanelSwitch()
        }
        // 翻译栏：写进输入框的译文留下（定下来），没译完的不再写
        if (uiState.value.toolPanelDisplay == ToolResult.LIVE.name) liveToolBar.close()
        toolPanelSession.close()
        // 面板相关 Overlay 页面（ToolPanel 纯展示页）开着时联动关闭
        val page = keyboardViewModel.page.value
        if (page is com.kingzcheung.xime.keyboard.KeyboardPage.Overlay &&
            page.route == OverlayRoute.ToolPanel
        ) {
            keyboardViewModel.closeOverlay()
        }
        uiState.value = uiState.value.copy(
            toolPanelVisible = false,
            toolPanelInputFocused = false,
            toolPanelPluginId = "",
            toolPanelTitle = "",
            toolPanelPrefillText = "",
            toolPanelItems = emptyList(),
            toolPanelDisplay = null,
            toolPanelUiNodes = null,
            toolPanelLoading = false,
            toolPanelRequestEpoch = toolPanelSession.panelEpoch,
            enterKeyText = editorEnterKeyText(),
        )
        ToolPanelEditTextHolder.editText = null
        syncInputTargetGeneration()
    }

    /**
     * 面板候选条目上屏：通过 [writeToolPanelItemToHost] 校验原宿主身份、连接与选区恢复结果。
     * 仅当宿主真正接受写入时才触发插件点击回执、中文联想学词并关闭面板；
     * 若选区恢复失败或宿主拒写，保留面板与候选供用户确认插入位置，绝不静默丢稿或错误学词。
     */
    internal fun commitToolPanelItem(item: com.kingzcheung.xime.plugin.core.api.PluginResultItem): ToolPanelCommitOutcome =
        commitToolPanelItem(text = item.text, itemId = item.id.ifEmpty { item.text })

    internal fun commitToolPanelItem(text: String, itemId: String = text): ToolPanelCommitOutcome {
        val binding = toolPanelSession.hostBinding
        val pluginId = toolPanelSession.pluginId.ifBlank { uiState.value.toolPanelPluginId }
        val outcome = writeToolPanelItemToHost(
            binding = binding,
            currentConnection = currentInputConnection,
            currentInputSessionId = uiState.value.inputSessionId,
            inputReadiness = inputReadiness,
            text = text,
        )
        when (outcome) {
            ToolPanelCommitOutcome.EDITOR_CHANGED -> {
                closeToolPanel()
            }
            ToolPanelCommitOutcome.SELECTION_FAILED -> {
                toolPanelSession.clearSelectionBinding()
                if (applicationContext != null) {
                    android.widget.Toast.makeText(
                        this,
                        "原选区已失效，请确认光标位置后重试",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            ToolPanelCommitOutcome.COMMIT_REJECTED -> {
                if (applicationContext != null) {
                    android.widget.Toast.makeText(
                        this,
                        "输入框未接受写入，候选已保留",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            ToolPanelCommitOutcome.COMMITTED -> {
                if (isChineseMode) {
                    predictionManager.appendCommittedText(text)
                    predictionManager.recordInput(text)
                }
                closeToolPanel()
                val closedEpoch = toolPanelSession.panelEpoch
                if (pluginId.isNotBlank()) {
                    serviceScope.launch(toolPanelSession.pluginLane) {
                        // 若用户在点击回调入通道前已重开新面板，跳过旧面板的 onPanelItemClick，防止清空新面板共享插件原文。
                        if (toolPanelSession.panelEpoch != closedEpoch) return@launch
                        runCatching {
                            (ExtensionManager.getPluginById(pluginId) as? ToolPlugin)?.onPanelItemClick(itemId)
                        }
                    }
                }
            }
        }
        return outcome
    }

    /**
     * 面板触发生成：通知插件输入变化并触发 generate，异步轮询取回最新面板状态。
     * 所有异步更新、报错提示与自动上屏都绑定唯一 [ToolPanelToken]，且自动上屏只消费本次请求
     * 自己产出的非空结果，绝不读取共享 UI 列表或跨面板误提交。
     */
    internal fun triggerToolPanelGenerate() {
        val pluginId = uiState.value.toolPanelPluginId
        if (!uiState.value.toolPanelVisible || pluginId.isBlank() || toolPanelSession.pluginId != pluginId) return
        // passive 纯展示面板：无生成语义，enter 不触发（数据由事件驱动 + InfoPanel 点击 action 刷新）
        if (uiState.value.toolPanelDisplay == ToolResult.PASSIVE.name) {
            return
        }
        if (uiState.value.toolPanelDisplay == TOOL_PANEL_EDITING_DISPLAY) {
            finishToolPanelEdit()
            return
        }
        if (uiState.value.toolPanelDisplay == ToolResult.LIVE.name) {
            // 翻译栏回车：等这句译完定下来，清空栏接着打下一句
            liveToolBar.finish()
            return
        }
        // 使用前授权检测：插件有未授权网络域名时先引导授权，不发起请求
        if (!com.kingzcheung.xime.plugin.PluginNetworkAuthHelper.ensureAuthorized(this, pluginId)) {
            return
        }
        val inputText = ToolPanelEditTextHolder.editText?.text?.toString() ?: ""
        val epochStartTime = System.currentTimeMillis()
        uiState.value = uiState.value.copy(toolPanelLoading = true)
        toolPanelSession.startRequest { token ->
            serviceScope.launch(toolPanelSession.pluginLane) {
                if (!toolPanelSession.isCurrent(token)) return@launch
                val plugin = ExtensionManager.getPluginById(pluginId) as? ToolPlugin
                if (plugin == null) {
                    withContext(Dispatchers.Main) {
                        if (toolPanelSession.isCurrent(token) && uiState.value.toolPanelVisible) {
                            uiState.value = uiState.value.copy(toolPanelLoading = false)
                        }
                    }
                    return@launch
                }
                val startedOk = runCatching {
                    plugin.onPanelInput(inputText)
                    plugin.onPanelAction("generate")
                }.isSuccess
                var latestProducedItems: List<com.kingzcheung.xime.plugin.core.api.PluginResultItem>? = null
                var completedNormally = false
                if (startedOk) {
                    val deadlineMs = android.os.SystemClock.uptimeMillis() + TOOL_PANEL_GENERATE_TIMEOUT_MS
                    while (coroutineContext[Job]?.isActive == true && toolPanelSession.isCurrent(token) && uiState.value.toolPanelVisible) {
                        val state = runCatching { plugin.getPanelState(inputText) }.getOrNull() ?: break
                        val items = state.items
                        val loading = state.loading
                        latestProducedItems = items
                        withContext(Dispatchers.Main) {
                            if (toolPanelSession.isCurrent(token) && uiState.value.toolPanelVisible) {
                                uiState.value = uiState.value.copy(
                                    toolPanelItems = items,
                                    toolPanelLoading = loading,
                                )
                            }
                        }
                        if (!loading) {
                            completedNormally = true
                            break
                        }
                        if (android.os.SystemClock.uptimeMillis() >= deadlineMs) {
                            break
                        }
                        delay(200)
                    }
                }
                withContext(Dispatchers.Main) {
                    if (!toolPanelSession.isCurrent(token) || !uiState.value.toolPanelVisible) return@withContext
                    if (!completedNormally) {
                        // 异常中断或轮询超时：清除未完成的半成品候选与 loading，避免重试栏把半成品当作可点击结果。
                        uiState.value = uiState.value.copy(
                            toolPanelItems = emptyList(),
                            toolPanelLoading = false,
                        )
                    } else if (uiState.value.toolPanelLoading) {
                        uiState.value = uiState.value.copy(toolPanelLoading = false)
                    }
                    val autoCommitItem = resolveToolPanelAutoCommitItem(
                        session = toolPanelSession,
                        token = token,
                        panelVisible = uiState.value.toolPanelVisible,
                        displayMode = uiState.value.toolPanelDisplay,
                        producedItems = latestProducedItems,
                        completed = completedNormally,
                    )
                    when {
                        autoCommitItem != null -> commitToolPanelItem(autoCommitItem)
                        !completedNormally || latestProducedItems.isNullOrEmpty() -> {
                            // 失败或空结果：若插件刚记录了错误，Toast 告知用户原因
                            val lastError = com.kingzcheung.xime.plugin.core.security.PluginErrorLog
                                .getLastError(pluginId)
                            val errorMessage = lastError?.message
                            if (!errorMessage.isNullOrEmpty() &&
                                lastError.timestamp >= epochStartTime
                            ) {
                                android.widget.Toast.makeText(
                                    this@XimeInputMethodService,
                                    errorMessage,
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * 面板所属插件被禁用/卸载时自动关闭面板（工具栏按钮候选池同步移除，
     * toolbar_buttons 偏好中残留 id 匹配不到自然不显示，无需清理偏好）。
     */
    private fun closeToolPanelIfPluginGone() {
        val state = uiState.value
        if (!state.toolPanelVisible) return
        val pluginId = state.toolPanelPluginId
        if (pluginId.isBlank()) return
        val stillEnabled = ExtensionManager.getAllInstalledPlugins().any {
            it.id == pluginId && SettingsPreferences.isPluginEnabled(this, it.id)
        }
        if (!stillEnabled) {
            closeToolPanel()
        }
    }

    /** 读取当前输入框选区（支持反向选区与非零 startOffset，同时记录选区原文供写回前核验防移位）。 */
    private fun readCurrentSelection(): ToolPanelSelectionSnapshot? {
        val ic = currentInputConnection ?: return null
        val liveIc = (ic as? TrackedInputConnection)?.base ?: ic
        return runCatching {
            val req = android.view.inputmethod.ExtractedTextRequest()
            val extracted = liveIc.getExtractedText(req, 0) ?: return@runCatching null
            val fallbackSel = runCatching { liveIc.getSelectedText(0) }.getOrNull()
            extractToolPanelSelection(
                startOffset = extracted.startOffset,
                selectionStart = extracted.selectionStart,
                selectionEnd = extracted.selectionEnd,
                extractedText = extracted.text,
                fallbackSelectedText = fallbackSel,
            )
        }.getOrNull()
    }

    /** 整个输入框的文字和范围；输入框只给出一段（startOffset > 0）或是空的就返回 null，不冒险替换。 */
    private fun readWholeField(): Pair<String, ToolPanelSelectionSnapshot>? {
        val ic = currentInputConnection ?: return null
        val liveIc = (ic as? TrackedInputConnection)?.base ?: ic
        return runCatching {
            val extracted = liveIc.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
            val text = extracted?.text?.toString()
            if (extracted == null || extracted.startOffset != 0 || text.isNullOrBlank()) null
            else text to ToolPanelSelectionSnapshot(start = 0, end = text.length, expectedText = text)
        }.getOrNull()
    }

    /** 收集面板上下文：仅选中文本；未选中时返回空串（不预填输入框全文/剪贴板，待用户自行输入）。 */
    /**
     * 工具面板上下文收集（选区 > 输入框选区 > 剪贴板）：
     * 对方消息通常来自聊天 App 复制而非输入框选区，剪贴板兜底是 AI 回复等
     * 插件拿到上下文的关键路径（插件契约见 plugins/ai-reply/main.lua）。
     */
    private fun collectToolPanelContext(): String {
        val ic = currentInputConnection
        if (ic != null) {
            runCatching {
                val sel = ic.getSelectedText(0)?.toString()
                if (!sel.isNullOrBlank()) return sel
            }
            runCatching {
                val req = android.view.inputmethod.ExtractedTextRequest()
                val extracted = ic.getExtractedText(req, 0)
                if (extracted != null && extracted.selectionStart >= 0 && extracted.selectionEnd >= 0 && extracted.selectionStart != extracted.selectionEnd) {
                    val t = extracted.text?.toString()
                    if (t != null) {
                        val s = minOf(extracted.selectionStart, extracted.selectionEnd).coerceIn(0, t.length)
                        val e = maxOf(extracted.selectionStart, extracted.selectionEnd).coerceIn(s, t.length)
                        if (e > s) return t.substring(s, e)
                    }
                }
            }
        }
        // 剪贴板兜底：无选区/无输入连接时取系统剪贴板
        runCatching {
            if (::clipboardManager.isInitialized) {
                clipboardManager.getCurrentClipboardText()?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        return ""
    }

    private fun ensureClipboardManagerInitialized() {
        if (!::clipboardManager.isInitialized) {
            Log.d(TAG, "ensureClipboardManagerInitialized: Initializing clipboard manager synchronously")
            try {
                clipboardManager = ClipboardManager.getInstance(this)
                clipboardItemsState.value = clipboardManager.clipboardItems.value
                quickSendItemsState.value = clipboardManager.quickSendItems.value
                Log.d(TAG, "ensureClipboardManagerInitialized: Clipboard manager initialized")
            } catch (e: Exception) {
                FileLogger.e(TAG, "ensureClipboardManagerInitialized: Failed to initialize clipboard manager", e)
            }
        }
    }

    override fun onCreateInputView(): View {
        keyboardContainer = VoiceKeyboardContainer(
            context = this,
            acceptTouchDown = { downTime ->
                (uiState.value.isDeploying || inputReadiness.acceptsEvent(downTime)).also { accepted ->
                    if (!accepted) noteInputDropped(if (inputReadiness.ticket() == null) "touch_not_ready" else "touch_before_ready")
                }
            },
            allowPreviewTouch = ::allowSettingsPreviewTouch,
            uiStateProvider = { uiState.value },
            onUiStateChanged = { newState -> uiState.value = newState },
            onPerformVibration = { view -> feedbackManager.hapticFeedback(view) },
            onPerformUndo = { pendingVoiceAction = { textCommit.performUndo() } },
            onPerformSearch = { pendingVoiceAction = { textCommit.performSearch() } },
            onStopRecognition = {
                endVoiceSession()
            },
            isRecording = { voiceRecordingStarted },
            setRecording = { voiceRecordingStarted = it },
            onVoiceDismiss = {
                val action = pendingVoiceAction
                pendingVoiceAction = null
                action?.invoke()
                endVoiceSession()
            },
            onTouchCancel = {
                pendingVoiceAction = null
                uiState.value = uiState.value.copy(
                    swipeCancelEpoch = uiState.value.swipeCancelEpoch + 1
                )
            }
        )
        // 编码气泡绘制在候选栏上方（栏外，drawBehind 负坐标）：insets 重构后容器
        // 物理高度 = Compose 内容总高（gravity BOTTOM），候选栏紧贴容器顶边，
        // 气泡落在容器顶边之外——关闭容器裁剪，气泡才能画进 inputArea 的空白区。
        // 仅影响越界绘制裁剪，不触碰容器高度/insets 计算路径。
        keyboardContainer.clipChildren = false

        updateKeyboardBottomInsets(window.window?.decorView?.rootWindowInsets)
        keyboardContainer.observeKeyboardBottomInsets(window.window, ::updateKeyboardBottomInsets)

        val composeView = ComposeView(this).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            composeViewRef = this
            // 键盘里所有能滑的列表都不要边缘拉伸回弹，见 NoKeyboardOverscroll。
            setContent { com.kingzcheung.xime.ui.keyboard.NoKeyboardOverscroll {
              androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                val inputWindowWidthDp = maxWidth.value.roundToInt().coerceAtLeast(1)
                val state = uiState.value
                // Reloaded key gaps/rows and split changes affect automatic geometry even
                // when the active input profile and stored dimensions remain unchanged.
                val keysConfigVersion = KeysConfigHelper.configVersion.collectAsState().value
                val keyboardPrefs = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences(isDarkTheme())
                val frostedGlass = keyboardPrefs.frostedGlass
                // 尺寸调整中的透明度控制整块键盘；玻璃表面参数仍由独立设置管理。
                val keyboardLayerOpacity = state.keyboardOpacity
                val page = keyboardViewModel.pageState.value
                // 同步语音听写期间的编码显示位置：开启语音时把编码临时切到键盘编码区，避免与语音实时正文冲突。
                val voiceInputRedirect = state.isVoiceMode || voiceRecordingStarted
                if (TerminalEditor.voiceActive != voiceInputRedirect) {
                    TerminalEditor.voiceActive = voiceInputRedirect
                }
                LaunchedEffect(voiceInputRedirect) {
                    if (voiceInputRedirect) {
                        if (inlineComposition.active) endComposingInputBox()
                    } else if (candidateState.value.isComposing) {
                        syncInlinePinyinLocation()
                    }
                }
                LaunchedEffect(page) {
                    if ((page as? KeyboardPage.Overlay)?.route !is OverlayRoute.Clipboard && clipboardKeyboard.active) {
                        clipboardKeyboard.reset()
                        clipboardRestoreCompact = false
                    }
                }
                val isHandwritingMode = (page.underlyingPage() as? KeyboardPage.Main)?.type == com.kingzcheung.xime.keyboard.MainType.HANDWRITING
                val handwritingExpansion = com.kingzcheung.xime.ui.keyboard.rememberHandwritingExpansion(
                    isHandwritingMode && !state.showKeyboardResize && !state.isCompact,
                    state.handwritingExpanded, state.inputSessionId, instant = state.handwritingRestored)
                val handwritingExpanded = handwritingExpansion.active
                val clipboardPanelOpen = !state.clipboardSearchVisible && !handwritingExpanded &&
                    clipboardPanelCanExpand(page, state.showKeyboardResize, state.isCompact)
                val imagePanelExpanded = clipboardPanelOpen && state.clipboardImagesExpanded
                LaunchedEffect(clipboardPanelOpen) {
                    if (!clipboardPanelOpen) {
                        clipboardMotionActive = false
                        clipboardFrozenInsetsTopPx = null
                    }
                }
                androidx.compose.runtime.LaunchedEffect(isHandwritingMode, state.isCompact, state.voiceCollapsed) {
                    if (!isHandwritingMode && uiState.value.handwritingExpanded)
                        uiState.value = uiState.value.copy(handwritingExpanded = false)
                    // 切回手写、从工具栏或语音悬浮条回到键盘时按上次的全屏/半屏打开；收起状态下不动。
                    else if (isInputViewShown) restoreHandwritingFullscreen()
                }
                val isDarkTheme = isDarkTheme()
                val roundedKeyboardBottom = com.kingzcheung.xime.ui.keyboard.rememberRoundedKeyboardBottom()
                // 固定键盘顶部统一为直角，不再开启柔化顶部边缘。
                val glassTopFeather = false
                // A see-through keyboard showing a panel (clipboard, emoji, symbols, editing, clipboard
                // search) blurs the app behind it, so the panel's text is not read through the app's.
                val panelBackdrop = com.kingzcheung.xime.ui.theme.panelNeedsBackdropBlur(frostedGlass.enabled,
                    page is KeyboardPage.Overlay || state.clipboardSearchVisible, keyboardLayerOpacity)
                val activeFloatingVoicePad = isFloatingVoicePadActive(state)
                SideEffect {
                    updateGlassOpacity(if (state.isCompact || state.voiceCollapsed || panelBackdrop) 1f else keyboardLayerOpacity)
                    updateGlassConfiguration(if (panelBackdrop) frostedGlass.copy(enabled = true) else frostedGlass, when {
                        state.isCompact || state.voiceCollapsed -> "hardware"
                        state.isFloatingMode || activeFloatingVoicePad -> "floating"
                        else -> "fixed"
                    })
                    if (state.isCompact || state.voiceCollapsed || state.isFloatingMode || activeFloatingVoicePad || roundedKeyboardBottom) {
                        updateGlassSurface("navigation", null)
                    }
                    updateGlassTopFeather(glassTopFeather)
                }
                val screenHeightDp = resources.configuration.screenHeightDp
                val physicalScreenDp = (resources.displayMetrics.heightPixels / resources.displayMetrics.density).roundToInt()
                val statusBarHeightDp = tryGetStatusBarHeightDp(this@XimeInputMethodService, window.window)
                val visibleNavBarHeightDp = tryGetVisibleNavBarHeightDp(this@XimeInputMethodService, window.window)
                // 用物理屏幕高度减去状态栏，保证不同 Android 版本一致
                val effectiveScreenH = if (state.isFloatingMode || activeFloatingVoicePad || state.showKeyboardResize || state.isCompact || state.voiceCollapsed) (physicalScreenDp - statusBarHeightDp).coerceAtLeast(1) else screenHeightDp
                val windowVisibleHeightDp = effectiveScreenH
                // 浮动窗口使用物理屏高，底部始终预留实际系统栏；不能根据配置屏高猜测已扣除。
                val floatingMinY = floatingMinimumBottomDp()
                val callbacks = rememberImeKeyboardCallbacks(this@XimeInputMethodService, floatingMinY, state, effectiveScreenH)
                keyboardCallbacks = callbacks
                if (settingsPreviewEditor && KeyboardPanelLaunch.previewVisible && KeyboardPanelLaunch.pendingPanel != null)
                    SideEffect { openPendingKeyboardPanel() }
                // The input controller belongs to the editor session, including compact-only starts.
                keyboardViewModel.attachServiceT9Controller(t9Controller)
                keyboardViewModel.bindT9Controller(callbacks)

                val screenWidthDp = inputWindowWidthDp
                val screenIsLandscape = isScreenLandscape()
                val heightBounds = KeyboardHeightProfiles.fixedBounds(this@XimeInputMethodService, screenIsLandscape)
                val activeBottomDp = keyboardBottomSpaceDp(state)
                val minimumBottomDp = imeBottomSpaceDp(fixedMinimumInsetPxState.value, resources.displayMetrics.density)
                val editingFixedBottom = state.showKeyboardResize && !state.isFloatingMode
                // 「底部位置」三档的留白都能调到 0（11-08），键盘调节的底边也一样能拖到屏幕底边（11-10「调不了」）。
                // 调节固定键盘时底边从哪里量起（11-03「用户点到哪儿就是哪儿」）：从屏幕底边量，底边能一直拖到屏幕底边，
                // 调低过的也从它现在真实的位置开始，确认后停在拖到的地方。
                val previewInsetDp = if (!editingFixedBottom) activeBottomDp else 0
                // 「重置」回到的位置，和确认时换算校准值的基准：贴底时是贴底位置，不贴底时是系统建议。
                val defaultBottomPadding = if (!editingFixedBottom) 0 else minimumBottomDp
                val geometryBottomSpace = if (state.isFloatingMode) floatingMinY else
                    state.keyboardBottomPaddingDp + activeBottomDp
                val protectedSize = remember(
                    screenWidthDp,
                    effectiveScreenH,
                    geometryBottomSpace,
                    state.isFloatingMode,
                    state.showKeyboardResize,
                    state.resizePreviewHeightDp,
                    state.resizePreviewWidthDp,
                    state.clipboardSearchFloatingHeightDp,
                    state.floatingWidthDp,
                    state.fixedWidthDp,
                    state.floatingOffsetX,
                    state.fixedOffsetX,
                    state.keyboardBottomPaddingDp,
                    state.keyboardHeightDp,
                    state.inputProfile.layout.kind,
                    state.isAsciiMode,
                    state.currentSchemaId,
                    keyboardPrefs.numberRow,
                    keyboardPrefs.splitKeyboardEnabled,
                    keyboardPrefs.splitGapPortrait,
                    keyboardPrefs.splitGapLandscape,
                    keysConfigVersion,
                ) {
                    resolveKeyboardSize(screenWidthDp, effectiveScreenH, geometryBottomSpace, state)
                }
                val keyboardHeight = protectedSize.height
                val handwritingFraction = handwritingExpansion.fraction
                fun handwritingSize(normal: Int, full: Int) = (normal + (full - normal) * handwritingFraction).roundToInt()
                val handwritingWidth = handwritingSize(protectedSize.width, screenWidthDp)
                val handwritingNormalX = if (state.isFloatingMode) state.floatingOffsetX else protectedSize.offsetX
                val handwritingOffsetX = handwritingSize(handwritingNormalX, 0)
                val contentBottomPaddingDp = if (handwritingExpanded || state.isFloatingMode) 0 else state.keyboardBottomPaddingDp
                // 按键区左右两边挡住系统边缘手势（「按键与手势」里的开关，默认关，11-20）：只管固定键盘平常的样子，
                // 悬浮、调节尺寸、手写全屏、收起时不挡。按键区底边以下的留白和系统导航那一条不算。
                val edgeExclusion = if (keyboardPrefs.edgeGestureExclusion && !state.isFloatingMode && !state.showKeyboardResize &&
                    !handwritingExpanded && !state.isCompact && !state.voiceCollapsed) {
                    val density = resources.displayMetrics.density
                    val barHeightDp = com.kingzcheung.xime.ui.keyboard.candidateBarHeightDp(
                        com.kingzcheung.xime.ui.keyboard.candidateBarScale(protectedSize.width.toFloat(), keyboardHeight.toFloat())
                    )
                    KeyboardEdgeExclusion(
                        keysBottomInsetPx = ((activeBottomDp + contentBottomPaddingDp) * density).roundToInt(),
                        keysHeightPx = (keyboardHeight * density).roundToInt(),
                        topBarHeightPx = (barHeightDp * density).roundToInt(),
                    )
                } else null
                SideEffect { keyboardContainer.setEdgeExclusion(edgeExclusion) }
                val floatingDragBarHeight = if (state.isFloatingMode && !handwritingExpanded) resources.configuration.floatingFooterHeightDp else 0
                // Keep a floating panel's bottom in place while it grows, and reserve its drag bar.
                val clipboardBottomSpace = if (state.isFloatingMode) {
                    state.floatingOffsetY.coerceIn(floatingMinY,
                        (effectiveScreenH - keyboardHeight - floatingDragBarHeight).coerceAtLeast(floatingMinY)) + floatingDragBarHeight
                } else fixedClipboardBottomDp(activeBottomDp, visibleNavBarHeightDp) + contentBottomPaddingDp
                // 工具面板、翻译栏开着时剪贴板照样在它们下面（见下面 toolPanelExtra），上拉的最高处给它们留出这一截。
                // 手机横屏（悬浮时按卡片下面剩的高度）放不下完整面板：一行的面板。
                val toolPanelCompact = com.kingzcheung.xime.ui.keyboard.toolPanelCompact(
                    keyboardHeight, effectiveScreenH - clipboardBottomSpace)
                val toolPanelAboveBar = com.kingzcheung.xime.ui.keyboard.toolPanelExtraHeight(
                    state.toolPanelVisible, state.toolPanelDisplay, toolPanelCompact)
                val clipboardExpansion = rememberClipboardPanelExpansion(
                    clipboardPanelOpen, state.inputSessionId,
                    clipboardPanelBounds(keyboardHeight, effectiveScreenH, clipboardBottomSpace + toolPanelAboveBar),
                    state.clipboardImagesExpanded,
                ) { expanded ->
                    uiState.value = uiState.value.copy(clipboardImagesExpanded = expanded)
                }
                com.kingzcheung.xime.ui.keyboard.HighRefreshWhile(clipboardExpansion?.isInMotion == true)
                LaunchedEffect(clipboardExpansion?.isInMotion, clipboardExpansion?.contentHeight) {
                    if (clipboardExpansion != null && !clipboardExpansion.isInMotion) {
                        clipboardMotionActive = false
                        clipboardFrozenInsetsTopPx = null
                        // 停在全展开高度时 updateHeight 因目标高度未变不会 requestLayout，显式触发重排以刷新 onComputeInsets 触摸区。
                        if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
                        window.window?.decorView?.requestApplyInsets()
                    }
                }
                // Clipboard search keeps the keyboard as it is: the results take the space the clipboard
                // would take when pulled up, above the keyboard and the search bar.
                // The container takes that height at once; the results slide in inside it (drawing only).
                // Growing the window frame by frame re-laid out the keyboard and the app behind it on
                // every frame, and opening stuttered on the phone.
                val clipboardSearchResultsHeight = com.kingzcheung.xime.ui.keyboard.clipboardSearchResultsTarget(
                    state.clipboardSearchVisible, clipboardPanelBounds(keyboardHeight, effectiveScreenH, clipboardBottomSpace), keyboardHeight,
                    available = effectiveScreenH - clipboardBottomSpace)
                // Too short for the two-row bar (phone landscape): one-row bar, no category row in the results.
                val clipboardSearchInline = state.clipboardSearchVisible && com.kingzcheung.xime.ui.keyboard.clipboardSearchInline(
                    keyboardHeight, effectiveScreenH - clipboardBottomSpace)
                // 浮动只收窄宽度，不再压缩按键行高或带入普通模式的底部留白。
                val effectiveKeyboardHeight = when {
                    handwritingExpanded -> handwritingSize(keyboardHeight, (effectiveScreenH - floatingMinY).coerceAtLeast(1))
                    clipboardExpansion != null -> clipboardExpansion.settledOrExpandedHeight
                    else -> keyboardHeight
                }
                val floatingCardContentHeight = effectiveKeyboardHeight + floatingDragBarHeight
                
                val density = LocalDensity.current
                // 统一使用 View 层多类型检测的 insets，避免 Compose
                // navigationBars 恒为手势条高度导致与系统栏（三键导航）差异被抹平。
                val navBarDp = activeBottomDp.dp
                val sharedBottomLiftSliderState = remember { com.kingzcheung.xime.ui.keyboard.BottomLiftSliderState() }
                val hasNavBar = navBarDp > 0.dp

                // 工具面板为"键盘上方的撑高面板"：显示时键盘总高增加面板高度（面板在键盘上方，
                // 不遮键盘按键），同时容器物理高度同步变大（updateHeight）→ IME insets 由系统确定性重算，
                // 关闭后容器还原，彻底避免 insets 残留与白色区域。
                // 菜单、表情、剪贴板等面板打开时照样算：工具面板、翻译栏、剪贴板搜索还画在候选栏上面（表情、符号也打进它们里面），
                // 面板只换掉下面的按键。以前打开面板就不算这一截，键盘先矮一截，面板又从顶上量候选栏高度，
                // 盖住了被往下推的工具栏（11-10：开着翻译栏打开菜单，工具栏图标画在菜单格子上）。
                // Clipboard editing uses a separate popup and does not resize the keyboard.
                // 与面板实际高度同一来源（toolPanelExtraHeight），否则容器比面板多/少一截，键盘被拉高。
                // PASSIVE 纯展示面板走 Overlay 全屏覆盖（键盘窗口内容区），不撑高。
                val toolPanelExtra = toolPanelAboveBar
                // Clipboard search adds its results and search panel above the keyboard like the tool panel.
                val overlayPanelExtra = toolPanelExtra + com.kingzcheung.xime.ui.keyboard.clipboardSearchExtraHeight(
                    state.clipboardSearchVisible, clipboardSearchResultsHeight, clipboardSearchInline)

                val isDark = isDarkTheme
                val hardwarePalette = com.kingzcheung.xime.ui.theme.resolveKeyboardPalette(state.themeId, isDark)
                val neutralHardwarePalette = com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette(isDark)
                val cardBg = hardwarePalette.background
                val keyboardBgColor = com.kingzcheung.xime.ui.theme.KeyboardThemes.getKeyboardBackgroundColor(state.themeId, isDark)
                val rootTheme = com.kingzcheung.xime.ui.theme.KeyboardThemes.getRenderingScheme(state.themeId)
                val contentHeight = if (state.showKeyboardResize) state.resizePreviewHeightDp else floatingCardContentHeight + overlayPanelExtra
                val liveCustomStyle = com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig()
                val rawStickerOverhangDp = if (state.showKeyboardResize || state.isCompact || state.voiceCollapsed || handwritingExpanded || settingsPreviewEditor) 0
                    else liveCustomStyle.requiredStickerTopOverhangDp()
                val dockedStickerOverhangDp = if (state.isFloatingMode) 0 else rawStickerOverhangDp
                val preeditLand = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                var preeditFloatingOffsetYDp by remember(preeditLand) {
                    mutableFloatStateOf(
                        com.kingzcheung.xime.settings.SettingsPreferences.preeditFloatingOffset(
                            this@XimeInputMethodService, preeditLand,
                        ).second,
                    )
                }
                androidx.compose.runtime.DisposableEffect(preeditLand) {
                    val prefs = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(this@XimeInputMethodService)
                    val yKey = if (preeditLand) com.kingzcheung.xime.settings.SettingsPreferences.KEY_PREEDIT_FLOATING_OFFSET_Y_LANDSCAPE
                        else com.kingzcheung.xime.settings.SettingsPreferences.KEY_PREEDIT_FLOATING_OFFSET_Y_PORTRAIT
                    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                        if (key == null || key == yKey) {
                            preeditFloatingOffsetYDp = com.kingzcheung.xime.settings.SettingsPreferences.preeditFloatingOffset(
                                this@XimeInputMethodService, preeditLand,
                            ).second
                        }
                    }
                    prefs.registerOnSharedPreferenceChangeListener(listener)
                    onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                }
                val liveCandidateTextSizeSp = com.kingzcheung.xime.ui.keyboard.rememberCandidateTextSize().toFloat()
                val preeditTopBandDp = if (state.isFloatingMode || state.showKeyboardResize || state.isCompact ||
                    state.voiceCollapsed || handwritingExpanded || settingsPreviewEditor
                ) 0 else {
                    val barScale = com.kingzcheung.xime.ui.keyboard.candidateBarScale(
                        (state.fixedWidthDp.takeIf { it > 0 } ?: inputWindowWidthDp).toFloat(),
                        state.keyboardHeightDp.toFloat(),
                    )
                    val customPreeditStyle = if (keyboardPrefs.preeditStyle == SettingsPreferences.PREEDIT_STYLE_BUBBLE) {
                        liveCustomStyle.activeFloatingPreedit()
                    } else {
                        liveCustomStyle.activeDockedPreedit()
                    }
                    val extraDragTopDp = if (keyboardPrefs.preeditStyle == SettingsPreferences.PREEDIT_STYLE_BUBBLE) {
                        dockedPreeditOverlayHost.dragExtraTopDp.intValue
                    } else 0
                    com.kingzcheung.xime.ui.keyboard.requiredPreeditTopBandDp(
                        showCodeInCandidateBar = keyboardPrefs.showCodeInCandidateBar,
                        showExpandedCandidatePreedit = keyboardPrefs.showExpandedCandidatePreedit,
                        preeditStyle = keyboardPrefs.preeditStyle,
                        candidateTextSizeSp = liveCandidateTextSizeSp,
                        customStyle = customPreeditStyle,
                        customTypoScale = liveCustomStyle.activeTypography().preeditTextScale,
                        floatingOffsetYDp = preeditFloatingOffsetYDp,
                        candidateBarScale = barScale,
                        extraDragTopDp = extraDragTopDp,
                    )
                }
                val maxTopBandDp = (effectiveScreenH - contentHeight - contentBottomPaddingDp - activeBottomDp).coerceAtLeast(0)
                val dockedTopBandDp = maxOf(dockedStickerOverhangDp, preeditTopBandDp).coerceAtMost(maxTopBandDp)
                if (clipboardExpansion != null) {
                    val actualHostCardHeightDp = if (state.isFloatingMode || state.showKeyboardResize || state.isCompact || handwritingExpanded) {
                        clipboardExpansion.settledOrExpandedHeight.toFloat()
                    } else {
                        (maxHeight.value - dockedTopBandDp - contentBottomPaddingDp - activeBottomDp - overlayPanelExtra - floatingDragBarHeight)
                            .coerceAtLeast(clipboardExpansion.collapsedHeight.toFloat())
                    }
                    clipboardExpansion.measuredHostHeightDp = actualHostCardHeightDp
                }
                val navigationStripCard = remember(state.isFloatingMode, state.isCompact, state.voiceCollapsed, state.showKeyboardResize) {
                    mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
                }
                // 动态背景（主题与外观 › 背景图片）：只动图片背景；游戏、系统省电、系统关了动画时不动，键盘收起时停。
                val backgroundMotionSettings = com.kingzcheung.xime.ui.theme.rememberBackgroundMotionSettings()
                // 轮播：「我的图片」主图在前，加上还在的轮播图片；不到两张不轮播。
                val backgroundSlidesContext = androidx.compose.ui.platform.LocalContext.current
                val backgroundSlides = remember(backgroundMotionSettings.slides, rootTheme.keyboardBackground) {
                    rootTheme.keyboardBackground?.takeIf { com.kingzcheung.xime.ui.theme.CustomImageTheme.isCustomImage(it) }?.src
                        ?.let { main -> (listOf(main) + com.kingzcheung.xime.ui.theme.CustomImageTheme.slides(
                            backgroundSlidesContext, backgroundMotionSettings.slides)).distinct() }
                        ?.takeIf { it.size > 1 } ?: emptyList()
                }
                val backgroundMotion = com.kingzcheung.xime.ui.theme.rememberKeyboardBackgroundMotion(
                    backgroundMotionSettings,
                    allowed = com.kingzcheung.xime.ui.theme.BackgroundMotionGate.allowed(
                        enabled = backgroundMotionSettings.enabled,
                        imageBackground = rootTheme.keyboardBackground?.type == "image",
                        game = backgroundMotionGame.value,
                        systemAllows = com.kingzcheung.xime.ui.theme.rememberSystemAllowsBackgroundMotion(backgroundMotionSettings.enabled),
                        surface = !state.isCompact && !state.voiceCollapsed,
                    ),
                    running = backgroundMotionWindowShown.value,
                    slides = backgroundSlides,
                )
                var gifBackdropCovered by remember { mutableStateOf(false) }
                val gifCoverReporter = remember { { covered: Boolean -> if (gifBackdropCovered != covered) gifBackdropCovered = covered } }
                XimeTheme(darkTheme = isDarkTheme, themeId = state.themeId) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.kingzcheung.xime.ui.theme.LocalGifBackdropCoverReporter provides gifCoverReporter,
                    ) {
                    val visibleBackdropContentHeight = if (state.showKeyboardResize) {
                        state.resizePreviewHeightDp.toFloat()
                    } else {
                        val visibleKbH = if (clipboardExpansion != null && !handwritingExpanded) {
                            clipboardExpansion.height
                        } else {
                            effectiveKeyboardHeight.toFloat()
                        }
                        visibleKbH + floatingDragBarHeight + overlayPanelExtra
                    }
                    com.kingzcheung.xime.ui.theme.KeyboardBackdropHost(
                        enabled = frostedGlass.enabled && !state.isCompact && !state.voiceCollapsed && !state.isFloatingMode && !activeFloatingVoicePad,
                        background = rootTheme.keyboardBackground, isDark = isDark,
                        fallback = cardBg, glass = frostedGlass,
                        backdropHeight = (visibleBackdropContentHeight + contentBottomPaddingDp + activeBottomDp).dp,
                        modifier = Modifier.fillMaxSize(),
                        clipboardInMotion = clipboardExpansion?.isInMotion == true,
                        topFeather = glassTopFeatherTop,
                        fixedCard = navigationStripCard.takeUnless { state.showKeyboardResize || handwritingExpanded },
                        motion = backgroundMotion,
                        gifRunning = backgroundMotionWindowShown.value && !gifBackdropCovered,
                    ) {
                        // Sync FrameLayout height with Compose content height
                        val totalDp = if (handwritingExpanded || state.showKeyboardResize || state.isCompact || state.voiceCollapsed || state.isFloatingMode || activeFloatingVoicePad) effectiveScreenH
                            else dockedTopBandDp + contentHeight + contentBottomPaddingDp + activeBottomDp
                        SideEffect {
                            if (activeStickerOverhangDp != dockedTopBandDp) {
                                activeStickerOverhangDp = dockedTopBandDp
                                if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
                            }
                            val editingPreview = settingsPreviewPanel == KeyboardPanelLaunch.Panel.RESIZE && state.showKeyboardResize
                            keyboardContainer.importantForAccessibility = if (settingsPreviewEditor && !editingPreview)
                                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                            currentResolvedKeyboardSize = protectedSize
                            // 容器物理高度 = Compose 内容总高（含底部留白），全模式统一。
                            // 容器高度变化 → View 层 relayout → traversal → onComputeInsets
                            // 自动以新高度重算并上报（ViewRootImpl 每次 traversal 都 dispatch
                            // OnComputeInternalInsetsListener，值变化即 setInsets），
                            // 无需 +1dp hack 强制造型变化。
                            handwritingNormalInsetDp = keyboardHeight + state.keyboardBottomPaddingDp + activeBottomDp
                            handwritingOverlayActive = handwritingExpanded
                            val inClipboardMotion = clipboardExpansion?.isInMotion == true
                            clipboardMotionActive = inClipboardMotion
                            if (state.isFloatingMode || activeFloatingVoicePad || state.showKeyboardResize || state.isCompact || handwritingExpanded) {
                                keyboardContainer.updateMatchParentHeight()
                            } else {
                                keyboardContainer.updateHeight(totalDp)
                            }
                            currentEffectiveKeyboardHeight = if (state.isFloatingMode) floatingCardContentHeight + overlayPanelExtra
                                else if (state.isCompact) HARDWARE_CANDIDATE_BAR_HEIGHT
                                else effectiveKeyboardHeight + overlayPanelExtra
                        }
                        // 软键盘与实体键盘共用红标订阅：异步更新到达、已读清除或统计清零时两套界面均实时刷新。
                        androidx.compose.runtime.LaunchedEffect(Unit) {
                            com.kingzcheung.xime.update.AppUpdater.badgeRevision.collect {
                                refreshToolbarSettingsAlert()
                            }
                        }
                        androidx.compose.runtime.LaunchedEffect(Unit) {
                            com.kingzcheung.xime.stats.TypingStats.alertRevision.collect {
                                refreshToolbarSettingsAlert()
                            }
                        }
                        if (state.isCompact) {
                          androidx.compose.runtime.CompositionLocalProvider(
                              com.kingzcheung.xime.ui.theme.LocalMaterialPalette provides
                                  com.kingzcheung.xime.ui.theme.MaterialPalette(cardBg, hardwarePalette.accent)) {
                          androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = activeBottomDp.dp)) {
                            SideEffect {
                                hardwareViewportWidthDp = maxWidth.value
                                hardwareViewportHeightDp = maxHeight.value
                            }
                            val hardwareExample = settingsPreviewEditor && settingsExample == KeyboardPanelLaunch.Example.Hardware
                            // 设置页预览：展示真实悬浮浮条，方便实时预览浮条大小和按钮开关。
                            val position = if (hardwareExample) {
                                HardwareToolbarPosition(0.5f, 0.72f)
                            } else hardwareToolbarPosition.value
                            val bottomDocked = position.isBottomDocked(state.hardwareOptions.dockAtEdge) && maxWidth >= 336.dp
                            // 合并底条与独立浮窗互相切换时清掉旧容器量得的候选显示个数，避免分离后候选栏被截短。
                            androidx.compose.runtime.LaunchedEffect(bottomDocked) {
                                keyRouter.clearHardwareShown()
                            }
                            val glass = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences(isDark).frostedGlass
                            // The keyboard backdrop supplies theme/glass color and opacity. Do not
                            // add visualMaterial here: its rim redraws an unwanted outline around
                            // both the tight preedit preview and the single-row candidate surface.
                            val hardwareSurface: @Composable () -> Modifier = {
                                Modifier.keyboardBackground(rootTheme.keyboardBackground, isDark, cardBg,
                                    frostedGlass = glass, translucentSurface = true)
                            }
                            val hardwareEnglish = !hardwareExample && (state.isAsciiMode || state.inputProfile.typesLettersDirectly)
                            val pendingPrediction by predictionManager.pendingRequest.collectAsState()
                            // The toolbar numbers 10 candidates; a longer engine page is shown in windows of 10.
                            // 候选只在实体键盘浮条这里读；放在外层会让每次候选变化都重组整个键盘。
                            val cand = if (hardwareExample) previewCandidates else candidateState.value
                            val hardwareWindow = if (hardwareExample) 0 else keyRouter.hardwareWindowStart(cand)
                            // 只打了大写字母（N、AGENTS）时数字原样接在后面上屏（#528），按了选不中，就不画编号。
                            val hardwareNumbers = !hardwareEnglish && !compositionIsAllCapitals(cand.inputText)
                            com.kingzcheung.xime.gloss.CandidateGlossary.revision // 词典加载完成后重组
                            com.kingzcheung.xime.rime.AuxCodeComments.revision // 辅助码表加载完成后重组
                            val hardwareAllowGloss = com.kingzcheung.xime.gloss.CandidateGlossary.shouldUseChineseGloss(
                                isAsciiMode = hardwareEnglish,
                                isRadicalLookupMode = state.isRadicalLookupMode,
                                profile = state.inputProfile,
                                preeditText = cand.preeditText,
                            )
                            val hardwareGlosses = hardwareAllowGloss &&
                                com.kingzcheung.xime.gloss.CandidateGlossary.isLoaded
                            val fullHardwarePresentation = hardwareCandidatePresentation(
                                cand,
                                hardwareEnglish,
                                predictionPending = pendingPrediction != 0L,
                                associationLimit = if (hardwareEnglish || state.hardwareOptions.showAssociations) HARDWARE_PAGE_SIZE else 0,
                            )
                            val rawHardwareCandidates = fullHardwarePresentation.window(hardwareWindow,
                                    if (hardwareExample) HARDWARE_PAGE_SIZE else keyRouter.hardwareWindowStep(cand, hardwareWindow)).let { shown ->
                                    // 释义/辅助码只换显示用注释，与屏幕候选栏同一规则。
                                    if (shown.association || !hardwareAllowGloss) shown
                                    else if (com.kingzcheung.xime.gloss.CandidateGlossary.physicalShiftHeld.value &&
                                        com.kingzcheung.xime.gloss.CandidateGlossary.isLoaded) {
                                        val (words, notes) = com.kingzcheung.xime.gloss.CandidateGlossary.swapped(shown.words, shown.comments)
                                        shown.copy(words = words, comments = notes)
                                    } else if (com.kingzcheung.xime.gloss.CandidateGlossary.isLoaded) {
                                        shown.copy(comments = com.kingzcheung.xime.gloss.CandidateGlossary.annotate(shown.words, shown.comments))
                                    } else if (com.kingzcheung.xime.rime.AuxCodeComments.isActive) {
                                        shown.copy(comments = com.kingzcheung.xime.rime.AuxCodeComments.annotate(shown.words, shown.comments))
                                    } else shown
                                }
                            val hardwareEnglishHold = remember(state.inputSessionId) {
                                arrayOfNulls<HardwareCandidatePresentation>(1)
                            }
                            val hardwareCandidates = stabilizeHardwareEnglishPresentation(
                                current = rawHardwareCandidates,
                                previous = hardwareEnglishHold[0],
                                state = cand,
                                english = hardwareEnglish,
                            )
                            SideEffect {
                                hardwareEnglishHold[0] = if (hardwareEnglish && rawHardwareCandidates.association &&
                                    rawHardwareCandidates.words.isNotEmpty() && !cand.englishCompletionUpdating &&
                                    !cand.englishFirstCompletionPending) {
                                    rawHardwareCandidates
                                } else if (!hardwareEnglish || (cand.pendingEnglishText.isEmpty() && rawHardwareCandidates.words.isEmpty() && !cand.englishNextWordsPending)) {
                                    null
                                } else {
                                    hardwareEnglishHold[0]
                                }
                            }
                            val hardwareEnglishPending = hardwareEnglish && (
                                cand.englishFirstCompletionPending ||
                                    cand.englishCompletionUpdating ||
                                    cand.englishNextWordsPending
                                )
                            val hardwareInputActive = (!hardwareEnglish && (cand.inputText.isNotEmpty() || cand.preeditText.isNotEmpty())) ||
                                (hardwareEnglish && cand.pendingEnglishText.isNotEmpty())
                            // 诊断（DeX 反馈「浮窗有时空白」）：正在打字却没有一个候选可显示，持续 0.8 秒就记一条。
                            val hardwareBlank = !hardwareEnglish && !hardwareExample && hardwareCandidates.words.isEmpty() &&
                                (cand.isComposing || cand.inputText.isNotEmpty())
                            if (hardwareBlank) androidx.compose.runtime.LaunchedEffect(cand.engineRevision, hardwareWindow) {
                                kotlinx.coroutines.delay(800)
                                val display = window.window?.decorView?.display
                                android.util.Log.w("CyIME-HW", "hardware-blank input=${cand.inputText.length} " +
                                    "candidates=${cand.candidates.size} windowStart=$hardwareWindow rev=${cand.engineRevision} " +
                                    "pending=$pendingPrediction docked=$bottomDocked pos=$position " +
                                    "viewport=${maxWidth.value}x${maxHeight.value}dp display=${display?.displayId}:${display?.name}")
                            }
                            val hardwareHighlight = keyRouter.hardwareCandidateHighlight(cand, hardwareEnglish,
                                predictionPending = pendingPrediction != 0L)
                            val hardwareLanguage = if (state.isAsciiMode) "EN" else when (state.inputProfile.language) {
                                com.kingzcheung.xime.settings.InputLanguage.ENGLISH -> "EN"
                                com.kingzcheung.xime.settings.InputLanguage.CHINESE -> "中"
                                com.kingzcheung.xime.settings.InputLanguage.CANTONESE -> "粤"
                                com.kingzcheung.xime.settings.InputLanguage.JAPANESE -> "あ"
                                else -> com.kingzcheung.xime.settings.LetterLanguage.of(state.inputProfile.language)?.badge
                                    ?: state.inputProfile.language.displayName
                            }
                            val selectHardwareCandidate: (Int) -> Unit = { index ->
                                if (hardwareCandidates.association) {
                                    val current = candidateState.value
                                    if ((hardwareEnglish || !predictionManager.hasPendingPrediction) &&
                                        state.inputSessionId == uiState.value.inputSessionId &&
                                        cand.pendingEnglishText == current.pendingEnglishText &&
                                        cand.associationCandidates == current.associationCandidates) {
                                        keyboardCallbacks?.onAssociationSelect?.invoke(index)
                                    }
                                } else if (cand.hasSameSelectionSource(candidateState.value)) {
                                    keyRouter.selectCandidate(hardwareWindow + index)
                                    keyRouter.resetHardwareCandidateSelection()
                                }
                            }
                            val previousHardwareCandidate: () -> Unit = {
                                if (cand.hasSameSelectionSource(candidateState.value)) {
                                    keyRouter.moveHardwareCandidate(-1)
                                }
                            }
                            val nextHardwareCandidate: () -> Unit = {
                                if (cand.hasSameSelectionSource(candidateState.value)) {
                                    keyRouter.moveHardwareCandidate(1)
                                }
                            }
                            // 实体键盘的候选图层置于浮条之上（先画浮条、再画候选），不做浮条避让，
                            // 避免与横/竖浮条互相顶偏或展开闪烁；选中上屏后浮条自然露出。
                            var hardwareClipboardFavorites by remember { mutableStateOf(false) }
                            val hardwarePickedKaomoji = remember { ArrayDeque<String>() }
                            HardwareKeyboardToolbar(
                                frostedGlass = glass,
                                selectedTextColor = neutralHardwarePalette.selectedText,
                                accentColor = neutralHardwarePalette.accent,
                                onShowKeyboard = { showScreenKeyboardFromHardware() },
                                onEmoji = { showScreenKeyboardFromHardware(OverlayRoute.Emoji) },
                                onClipboard = { showScreenKeyboardFromHardware(OverlayRoute.Clipboard()) },
                                onSettings = { schemaController.openSettings() },
                                showSettingsBadge = toolbarSettingsAlert.value && !settingsPreviewEditor,
                                idleFade = state.hardwareOptions.idleFade,
                                scale = state.hardwareOptions.toolbarScale,
                                showToken = hardwareToolbarShowToken.value,
                                wakeToken = hardwareToolbarWakeToken.value,
                                clipboardPopoverContent = { closePopover ->
                                    androidx.compose.runtime.CompositionLocalProvider(
                                        com.kingzcheung.xime.clipboard.LocalClipboardKeyboardNavigation provides clipboardKeyboard,
                                    ) {
                                        com.kingzcheung.xime.ui.menubar.ClipboardView(
                                            clipboardItems = clipboardItemsState.value,
                                            quickSendItems = quickSendItemsState.value,
                                            selectedTab = 0,
                                            backgroundColor = Color.Transparent,
                                            keyTextColor = neutralHardwarePalette.candidateText,
                                            keyBgColor = neutralHardwarePalette.key,
                                            viewModel = keyboardViewModel,
                                            onSelectItem = { text ->
                                                callbacks.onClipboardRecordCommitted?.invoke()
                                                textCommit.selectClipboardItem(text)
                                                if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(this@XimeInputMethodService)) {
                                                    closePopover()
                                                }
                                            },
                                            onSplitWords = { text, _ ->
                                                closePopover()
                                                showScreenKeyboardFromHardware(OverlayRoute.SplitWords(text))
                                            },
                                            onBack = closePopover,
                                            onFavoritesModeChange = { hardwareClipboardFavorites = it },
                                            onPullRemote = callbacks.onClipboardPullRemote,
                                            pullRemoteAvailable = state.clipboardSyncEnabled,
                                            onImageSelect = { image ->
                                                callbacks.onClipboardRecordCommitted?.invoke()
                                                callbacks.onClipboardImageSelect?.invoke(image)
                                                if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(this@XimeInputMethodService)) {
                                                    closePopover()
                                                }
                                            },
                                            onImageShare = callbacks.onClipboardImageShare,
                                            onSystemImagePaste = callbacks.onClipboardImageSystemPaste,
                                            onTranslateText = callbacks.onClipboardTranslate?.takeIf { callbacks.clipboardTranslateAvailable() },
                                            initialFavorites = hardwareClipboardFavorites,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                },
                                emojiPopoverContent = { closePopover ->
                                    com.kingzcheung.xime.ui.keyboard.EmojiKeyboardLayout(
                                        onDeleteFace = callbacks.onDeleteKaomoji,
                                        pickedKaomoji = hardwarePickedKaomoji,
                                        onEmojiSelect = { emoji ->
                                            if (emoji == "delete" || emoji == "clear_composition" || emoji == "clear_all" ||
                                                emoji == "undo_clear" || emoji == "enter"
                                            ) {
                                                callbacks.onKeyPress(emoji, false)
                                            } else {
                                                (callbacks.onCommitExactText ?: callbacks.onCommitText)?.invoke(emoji)
                                            }
                                        },
                                        onImageEmojiSelect = { imagePath ->
                                            callbacks.onCommitImage?.invoke(imagePath)
                                        },
                                        onBack = closePopover,
                                        backgroundColor = Color.Transparent,
                                        textColor = neutralHardwarePalette.candidateText,
                                        accentColor = neutralHardwarePalette.accent,
                                        keyBgColor = neutralHardwarePalette.key,
                                        specialKeyBackgroundColor = neutralHardwarePalette.key,
                                        specialKeyTextColor = neutralHardwarePalette.candidateText,
                                        enterKeyText = state.enterKeyText,
                                        isFloatingMode = true,
                                        onKeyPressDown = callbacks.onKeyPressDown,
                                        bottomPaddingDp = 0,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                },
                                onPopoverBoundsChanged = { updateHardwarePopoverBounds(it) },
                                autoCollapse = buildSet {
                                    if (state.hardwareOptions.collapseKeyboard) add("keyboard")
                                    if (state.hardwareOptions.collapseLanguage) add("language")
                                    if (state.hardwareOptions.collapseEmoji) add("emoji")
                                    if (state.hardwareOptions.collapseClipboard) add("clipboard")
                                    if (state.hardwareOptions.collapseVoice) add("voice")
                                    if (state.hardwareOptions.collapseSettings) add("settings")
                                },
                                // 物理键盘工具条语音键原地切换听写，不强行弹屏幕键盘。
                                onVoice = { toggleHardwareMicrophoneInPlace() },
                                voiceActive = state.isVoiceMode,
                                voiceAmplitudeProvider = { voiceAmplitudeState.value },
                                voiceRecognitionState = state.voiceRecognitionState,
                                onSwitchLanguage = { switchHardwareLanguage() },
                                languageLabel = hardwareLanguage,
                                statusText = if (state.isDeploying) state.deploymentMessage.lineSequence().firstOrNull()
                                    ?.takeIf { it.isNotBlank() } ?: "词库加载中，请稍候" else null,
                                languageActions = com.kingzcheung.xime.ui.keyboard.KeyboardInputActions(
                                    schemas = com.kingzcheung.xime.settings.InputModes.available(state.schemas),
                                    currentInputModeId = com.kingzcheung.xime.settings.InputModes.selectedId(state.currentSchemaId, state.isAsciiMode),
                                    fieldNativeModeId = state.currentSchemaId.takeIf { state.isAddressField },
                                    onSwitchSchema = { id -> if (inputReadiness.ticket() != null) schemaController.switchSchema(id) },
                                ),
                                cursorAnchor = state.cursorAnchor,
                                editorBounds = state.editorBounds,
                                avoidEditor = state.hardwareOptions.avoidEditor,
                                dockAtEdge = state.hardwareOptions.dockAtEdge,
                                positionLocked = state.hardwareOptions.lockPosition,
                                capsLock = hardwareCapsLockState.value,
                                backgroundColor = cardBg,
                                surface = hardwareSurface,
                                bottomDocked = bottomDocked,
                                bottomCandidateContent = if (hardwareCandidates.words.isEmpty()) null else {
                                  {
                                    HardwareCandidateRow(
                                        hardwareCandidates.words, hardwareCandidates.comments,
                                        hardwareHighlight,
                                        hardwareCandidates.hasPreviousPage, hardwareCandidates.hasNextPage,
                                        CandidateBarVisuals(cardBg, neutralHardwarePalette.candidateText, Color.Transparent,
                                            neutralHardwarePalette.accent, neutralHardwarePalette.selectedText,
                                            isDarkTheme = isDark, preeditBackgroundColor = neutralHardwarePalette.key),
                                        selectHardwareCandidate,
                                        previousHardwareCandidate.takeUnless { hardwareCandidates.association },
                                        nextHardwareCandidate.takeUnless { hardwareCandidates.association },
                                        showNumberLabels = hardwareNumbers,
                                        commentsAreGlosses = hardwareGlosses && !hardwareCandidates.association,
                                        onShown = { words, count -> keyRouter.reportHardwareShown(words, count) })
                                  }
                                },
                                composing = !hardwareCandidates.association && hardwareCandidates.words.isNotEmpty(),
                                candidatesRevision = cand.engineRevision,
                                contentColor = neutralHardwarePalette.candidateText,
                                position = position,
                                onPositionChange = {
                                    hardwareToolbarPosition.value = it
                                    if (!hardwareExample) {
                                        com.kingzcheung.xime.settings.HardwareKeyboardPreferences.setToolbarPosition(this@XimeInputMethodService, it)
                                    }
                                },
                                onBoundsChanged = { updateHardwareSurfaceBounds(toolbar = true, it) },
                            )
                            // 实体键盘的候选也按输入语言的写法画汉字（见 inputTextLocaleTag）。
                            com.kingzcheung.xime.ui.keyboard.ProvideInputTextLocale(state.inputProfile.language, state.inputProfile.scheme,
                                keyboardPrefs.traditionalOutput) {
                                HardwareKeyboardCandidateBar(
                                    frostedGlass = glass,
                                    inputText = if (hardwareEnglish) "" else cand.inputText,
                                    preeditText = if (hardwareEnglish) "" else cand.shownPreedit(state.inputProfile),
                                    showPreedit = keyboardPrefs.showCodeInCandidateBar || state.inputTarget.isInternal,
                                    candidates = hardwareCandidates.windowWords(),
                                    hasNextPage = hardwareCandidates.hasNextPage,
                                    hasPrevPage = hardwareCandidates.hasPreviousPage,
                                    cursorAnchor = state.cursorAnchor.takeIf { state.hardwareOptions.followCursor },
                                    highlightIndex = hardwareHighlight,
                                    cardBackgroundColor = cardBg,
                                    candidateTextColor = neutralHardwarePalette.candidateText,
                                    activeColor = neutralHardwarePalette.accent,
                                    selectedTextColor = neutralHardwarePalette.selectedText,
                                    preeditBackgroundColor = neutralHardwarePalette.key,
                                    comments = hardwareCandidates.comments,
                                    commentsAreGlosses = hardwareGlosses && !hardwareCandidates.association,
                                    onPrevious = previousHardwareCandidate.takeUnless { hardwareCandidates.association },
                                    onNext = nextHardwareCandidate.takeUnless { hardwareCandidates.association },
                                    onCandidateSelect = selectHardwareCandidate,
                                    bottomDocked = bottomDocked,
                                    // 英文直接输入的补全不编号：数字、空格照字面打（hello123），按了选不中（#526），和工具条一样。
                                    showNumberLabels = hardwareNumbers,
                                    surface = hardwareSurface,
                                    onPreeditBoundsChanged = { updateHardwarePreeditBounds(it) },
                                    onBoundsChanged = { updateHardwareSurfaceBounds(toolbar = false, it) },
                                    avoidBoundsInWindow = hardwareToolbarBounds.value.takeIf { bottomDocked },
                                    avoidCaret = state.cursorAnchor,
                                    onShown = { words, count -> keyRouter.reportHardwareShown(words, count) },
                                    inputActive = hardwareInputActive,
                                    inputSessionId = state.inputSessionId,
                                    gridCandidates = if (hardwareCandidates.association) hardwareCandidates.words
                                        else fullHardwarePresentation.words.drop(hardwareWindow).take(30),
                                    isDarkTheme = isDark,
                                    expandToken = hardwareCandidateExpandToken.intValue,
                                    voiceActive = state.isVoiceMode,
                                    voiceAmplitudeProvider = { voiceAmplitudeState.value },
                                    voiceRecognitionState = state.voiceRecognitionState,
                                    voiceModelLoading = state.voiceModelLoading,
                                    onVoiceToggle = if (state.isSttEnabled) ({ toggleHardwareMicrophoneInPlace() }) else null,
                                    onVoicePillBoundsChanged = { updateHardwareVoicePillBounds(it) },
                                    onExpandedChanged = { expanded -> keyRouter.setHardwareBarExpanded(expanded) },
                                )
                            }
                          }
                          }
                        } else {
                        // The navigation strip and keyboard sample one backdrop in window coordinates;
                        // this strip draws only its own slice, never a separately fitted glass image.
                        // 键盘内容通过 offset 上移 activeBottomDp 留出导航栏空间。
                        // 浮动模式：卡片由 KeyboardView 内部 FloatingKeyboardContainer 自绘背景与定位，此处不做背景/偏移。
                        // 固定卡片在窗口里的位置：导航条的渐变/图片接着卡片底边铺，不另起一段。
                        // 「填满留空处」：固定卡片两侧的留空用键盘背景铺满（默认镂空，透出后面的应用）。
                        // 先无条件读取，避免放在 && 后在条件切换（如全屏手写）时跳过 remember 引发槽位错位崩溃。
                        val fillBlankAreas = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences(isDark).fillBlankAreas
                        if (!state.isFloatingMode && !activeFloatingVoicePad && !handwritingExpanded && fillBlankAreas) {
                            val corner = com.kingzcheung.xime.ui.keyboard.FloatingKeyboardCardCorner
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = keyboardLayerOpacity }
                                    .keyboardBackgroundBesideCard(rootTheme.keyboardBackground, isDark, keyboardBgColor,
                                        card = { navigationStripCard.value },
                                        frostedGlass = frostedGlass,
                                        topCorner = 0.dp,
                                        bottomCorner = if (roundedKeyboardBottom) corner else 0.dp)
                            )
                        }
                        if (!state.isFloatingMode && !activeFloatingVoicePad && !roundedKeyboardBottom) {
                            val filledSides = !handwritingExpanded && fillBlankAreas
                            // 卡片底下系统按钮那条只和卡片一样宽，卡片底色接到屏幕底边；「填满留空处」开着时仍整宽。
                            // 全屏手写：画板透明，这条接着底下那块按键（11-09：以前整宽另铺，和按键那块断开）。
                            val stripCard = { if (handwritingExpanded) handwritingFooterCard.value else navigationStripCard.value }
                            NavigationStripBelowCard(
                                height = activeBottomDp.dp,
                                card = stripCard(),
                                followCard = !filledSides,
                                onBounds = { updateGlassSurface("navigation", it) },
                                surface = Modifier
                                    .graphicsLayer { alpha = keyboardLayerOpacity }
                                    .keyboardBackgroundBelowCard(rootTheme.keyboardBackground, isDark, keyboardBgColor,
                                        card = stripCard, frostedGlass = frostedGlass, filledSides = filledSides),
                            )
                        }
                        Box(
                            modifier = if (handwritingExpanded) Modifier.fillMaxWidth().height(effectiveKeyboardHeight.dp)
                                .align(androidx.compose.ui.Alignment.BottomCenter).offset(y = (-handwritingSize(
                                    if (state.isFloatingMode) state.floatingOffsetY.coerceAtLeast(floatingMinY) else activeBottomDp,
                                    activeBottomDp)).dp)
                            else if (activeFloatingVoicePad || com.kingzcheung.xime.ui.keyboard.usesFullKeyboardHost(
                                state.isFloatingMode, state.showKeyboardResize
                            )) {
                                // 正常悬浮也必须全高。确认后缩成键盘高度会让上移的卡片被图层裁掉。
                                Modifier.fillMaxSize()
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .height((dockedTopBandDp + floatingCardContentHeight + contentBottomPaddingDp + overlayPanelExtra).dp)
                                    .align(androidx.compose.ui.Alignment.BottomCenter)
                                    .then(if (state.isFloatingMode) Modifier else Modifier.offset(y = (-activeBottomDp).dp))
                            }
                        ) {
                        CompositionLocalProvider(
                            com.kingzcheung.xime.clipboard.LocalClipboardKeyboardNavigation provides clipboardKeyboard,
                            LocalStretchFactor provides state.stretchFactor,
                            LocalClipboardPanelExpansion provides clipboardExpansion,
                            com.kingzcheung.xime.ui.keyboard.LocalToolbarSettingsBadge provides (toolbarSettingsAlert.value && !settingsPreviewEditor),
                        ) {
                            // 注意：kbState 只承载键盘按键/布局状态，不承载候选数据。
                            // 候选数据单独通过 candidateState 传给 KeyboardView。
                            // remember 的 key 均为候选无关依赖：候选变化时 kbState 实例保持不变，
                            // KeyboardView（按键区）跳过重组，只有读取 candidateState 的候选栏重组，
                            // 避免长按退格时高频候选更新触发整个键盘重组导致候选栏闪烁。
                            val kbState = remember(
                                state,
                                isDarkTheme,
                                effectiveKeyboardHeight,
                                // Without this key the keyboard view kept a stale results height (0) and the keys
                                // stretched into the results.
                                clipboardSearchResultsHeight, clipboardSearchInline, toolPanelCompact,
                                handwritingExpanded, handwritingWidth, handwritingOffsetX,
                                protectedSize,
                                floatingMinY,
                            isHandwritingMode,
                            clipboardItemsState.value,
                            quickSendItemsState.value,
                            recentClipboardItemsState.value,
                            calculatorEngine.isActive(),
                            ) {
                                KeyboardUiState(
                                    clipboardImagesExpanded = imagePanelExpanded,
                                    rejectedCommitText = state.rejectedCommitText,
                                    isAsciiMode = state.isAsciiMode,
                                    schemaName = if (state.isAsciiMode) "英文" else state.schemaName,
                                    currentSchemaId = state.currentSchemaId,
                                    schemas = state.schemas,
                                    schemaSwitches = state.schemaSwitches,
                                    enterKeyText = state.enterKeyText,
                                    isDarkTheme = isDarkTheme,
                                    darkMode = state.darkMode,
                                    themeId = state.themeId,
                                    handwritingExpanded = handwritingExpanded,
                                    handwritingControlsWidthDp = protectedSize.width,
                                    handwritingControlsOffsetX = handwritingNormalX - handwritingOffsetX,
                                    handwritingNormalHeightDp = keyboardHeight,
                                    keyboardHeightDp = effectiveKeyboardHeight,
                                    keyboardWidthDp = if (handwritingExpanded) handwritingWidth else protectedSize.width,
                                    keyboardBottomPaddingDp = contentBottomPaddingDp + (activeBottomDp - previewInsetDp),
                                    keyboardOpacity = state.keyboardOpacity,
                                    // 词库部署/加载期间键盘区显示加载页（之前没传进来，加载页从不出现）。
                                    isDeploying = state.isDeploying,
                                    deploymentMessage = state.deploymentMessage,
                                    clipboardItems = clipboardItemsState.value,
                                    quickSendItems = quickSendItemsState.value,
                                    recentClipboardItems = recentClipboardItemsState.value,
                                    isVoiceMode = state.isVoiceMode,
                                    voiceSticky = state.voiceSticky,
                                    voiceContinuousSession = state.voiceContinuousSession,
                                    spaceVoiceContinuousOverride = state.spaceVoiceContinuousOverride,
                                    voiceBottomActive = state.voiceButtonState.bottomActive,
                                    voiceLeftActive = state.voiceButtonState.leftActive,
                                    voiceRightActive = state.voiceButtonState.rightActive,
                                    voicePluginName = state.voicePluginName,
                                    voiceNotice = state.voiceNotice,
                                    forgetUndoMessage = state.forgetUndoMessage,
                                    schemePreparing = state.schemePreparing,
                                    voiceRecognitionState = state.voiceRecognitionState,
                                    voiceModelLoading = state.voiceModelLoading,
                                    voiceRecognizedText = state.voiceRecognizedText,
                                    isSttEnabled = state.isSttEnabled,
                                    toolbarButtons = state.toolbarButtons,
                                    menuButtons = state.menuButtons,
                                    toolbarPluginButtons = state.toolbarPluginButtons,
                                    isCalculatorMode = calculatorEngine.isActive(),
                                    inputSessionId = state.inputSessionId,
                                    isAddressField = state.isAddressField,
                                    isFloatingMode = state.isFloatingMode && !handwritingExpanded,
                                    isFloatingVoicePad = activeFloatingVoicePad,
                                    isHandwritingMode = isHandwritingMode,
                                    isRadicalLookupMode = state.isRadicalLookupMode,
                                    // Floating cards remain draggable even when an old size is being protected.
                                    floatingOffsetX = state.floatingOffsetX,
                                    floatingOffsetY = state.floatingOffsetY,
                                    floatingRotation = if (state.isFloatingMode && !handwritingExpanded) state.floatingRotation else 0f,
                                    floatingMinOffsetY = floatingMinY,
                                    floatingScreenHeightDp = effectiveScreenH,
                                    resizePreviewWidthDp = state.resizePreviewWidthDp,
                                    floatingWidthDp = state.floatingWidthDp,
                                    fixedWidthDp = if (handwritingExpanded) handwritingWidth else state.fixedWidthDp,
                                    fixedOffsetX = if (handwritingExpanded) handwritingOffsetX else protectedSize.offsetX,
                                    t9ResetSignal = state.t9ResetSignal,
                                    swipeCancelEpoch = state.swipeCancelEpoch,
                                    t9RightCandidateSelectedCount = state.t9RightCandidateSelectedCount,
                                    t9SelectedCandidatePinyin = state.t9SelectedCandidatePinyin,
                                    showQuickSendForm = state.showQuickSendForm,
                                    quickSendFormFocused = state.quickSendFormFocused,
                                    quickSendEditingItemId = state.quickSendEditingItemId,
                                    quickSendEditingItemText = state.quickSendEditingItemText,
                                    quickSendEditingItemCode = state.quickSendEditingItemCode,
                                    quickSendEditingItemTitle = state.quickSendEditingItemTitle,
                                    quickSendEditingEnglishWord = state.quickSendEditingEnglishWord,
                                    quickSendDraftKind = state.quickSendDraftKind,
                                    quickSendReturnToFavorites = state.quickSendReturnToFavorites,
                                    quickSendDraftGeneration = state.quickSendDraftGeneration,
                                    toolPanelVisible = state.toolPanelVisible,
                                    toolPanelInputFocused = state.toolPanelInputFocused,
                                    clipboardSearchVisible = state.clipboardSearchVisible,
                                    clipboardSearchResultsHeight = clipboardSearchResultsHeight,
                                    clipboardSearchInline = clipboardSearchInline,
                                    toolPanelCompact = toolPanelCompact,
                                    toolPanelPluginId = state.toolPanelPluginId,
                                    toolPanelTitle = state.toolPanelTitle,
                                    toolPanelPrefillText = state.toolPanelPrefillText,
                                    toolPanelItems = state.toolPanelItems,
                                    toolPanelLoading = state.toolPanelLoading,
                                    toolPanelRequestEpoch = state.toolPanelRequestEpoch,
                                    toolPanelDisplay = state.toolPanelDisplay,
                                    toolPanelUiNodes = state.toolPanelUiNodes,
                                    clipboardSyncEnabled = state.clipboardSyncEnabled,
                                )
                            }
                            val hapticView = LocalView.current
                            val resizeControls: (@Composable () -> Unit)? = if (state.showKeyboardResize) {
                                {
                              var bottomEdited by remember(state.isFloatingMode) { mutableStateOf(false) }
                              val resetBottomSpace = if (state.isFloatingMode) floatingMinY else activeBottomDp + contentBottomPaddingDp
                              val resetSize = remember(
                                  screenWidthDp,
                                  effectiveScreenH,
                                  resetBottomSpace,
                                  state.isFloatingMode,
                                  state.inputProfile.layout.kind,
                                  state.isAsciiMode,
                                  state.currentSchemaId,
                                  keyboardPrefs.numberRow,
                                  keyboardPrefs.splitKeyboardEnabled,
                                  keyboardPrefs.splitGapPortrait,
                                  keyboardPrefs.splitGapLandscape,
                              ) {
                                  resolveKeyboardSize(screenWidthDp, effectiveScreenH, resetBottomSpace, state, reset = true)
                              }
                              KeyboardResizeOverlay(
                                     onPreviewControlsPositioned = if (!settingsPreviewEditor) null else { r ->
                                         if (settingsResizeBounds != r) {
                                             settingsResizeBounds = r
                                             keyboardContainer.requestLayout()
                                         }
                                     },
                                     initialHeightDp = effectiveKeyboardHeight,
                                     // 左右边/四角可调宽度：边界与屏宽一致，与几何纯函数同源。
                                     initialWidthDp = state.resizePreviewWidthDp,
                                     minWidthDp = com.kingzcheung.xime.ui.keyboard.keyboardWidthBounds(resources.configuration.screenWidthDp).first,
                                     maxWidthDp = com.kingzcheung.xime.ui.keyboard.keyboardWidthBounds(resources.configuration.screenWidthDp).last,
                                     defaultHeightDp = SettingsPreferences.getDefaultKeyboardHeightDp(this@XimeInputMethodService, screenIsLandscape),
                                     defaultSize = resetSize,
                                     currentBottomPaddingDp = contentBottomPaddingDp + (activeBottomDp - previewInsetDp),
                                     defaultBottomPaddingDp = defaultBottomPadding,
                                     isFloatingMode = state.isFloatingMode,
                                     initialOpacity = state.keyboardOpacity,
                                     onFloatingModeChange = { enabled ->
                                         restoreKeyboardDisplayMode(enabled, floatingMinY, persist = false)
                                     },
                                     // 屏幕太窄（手机竖屏）时分体按钮显示未选中并禁用，存着的「分体键盘」不动。
                                     isSplitKeyboard = SettingsPreferences.isSplitKeyboardShown(this@XimeInputMethodService),
                                     // 始终传入回调：当前方案不支持分体时由覆盖层禁用按钮，
                                     // 而不是让按钮整个消失（用户无法判断是禁用还是坏了）。
                                     splitKeyboardSupported = com.kingzcheung.xime.ui.keyboard.splitsFullWidth(state.currentSchemaId, state.isAsciiMode, state.isFloatingMode) &&
                                         com.kingzcheung.xime.ui.keyboard.SplitKeyboardGeometry.fitsScreen(resources.configuration.screenWidthDp),
                                     onSplitKeyboardChange = { enabled -> SettingsPreferences.setSplitKeyboardEnabled(this@XimeInputMethodService, enabled) },
                                     onPositionDrag = { dx, dy -> callbacks.onFloatingKeyboardDrag?.invoke(dx, dy) },
                                     onPositionDragEnd = { callbacks.onFloatingKeyboardDragEnd?.invoke() },
                                     onSnapFeedback = { feedbackManager.hapticFeedback(hapticView) },
                                     onRotationConfirm = { degrees -> callbacks.onFloatingKeyboardRotate?.invoke(degrees) },
                                     modeSwitchTarget = { toFloating, hostW, hostH ->
                                         val d = resources.displayMetrics.density
                                         if (toFloating) resolveFloatingSwitchRect(hostW, hostH, floatingMinY)
                                         else resolveKeyboardDockTarget((hostW / d).roundToInt().coerceAtLeast(1), uiState.value)
                                             .rectInHost(hostW, hostH, d)
                                     },
                                     onOpacityChange = { opacity ->
                                         resizeOpacityDrafts[uiState.value.isFloatingMode] = opacity
                                         uiState.value = uiState.value.copy(keyboardOpacity = opacity)
                                     },
                                     onHeightChange = { newHeight ->
                                       uiState.value = uiState.value.copy(
                                           resizePreviewHeightDp = newHeight
                                       )
                                   },
                                   onGeometryChange = { geometry ->
                                       // 悬浮矩形拖动：一次写入宽度/高度/水平偏移/底边偏移，四个值同源。
                                       // 分体两半总是贴边占满宽度，不覆盖非分体时保存的宽度和水平位置。
                                       val split = splitFullWidthActive(uiState.value)
                                       if (uiState.value.isFloatingMode) uiState.value = uiState.value.copy(
                                           resizePreviewWidthDp = if (split) uiState.value.resizePreviewWidthDp else geometry.widthDp,
                                           resizePreviewHeightDp = geometry.heightDp,
                                           floatingOffsetX = if (split) uiState.value.floatingOffsetX else geometry.horizontalOffsetDp,
                                           floatingOffsetY = geometry.bottomOffsetDp,
                                       ) else if (!split) uiState.value = uiState.value.copy(
                                           fixedWidthDp = geometry.widthDp,
                                           fixedOffsetX = geometry.horizontalOffsetDp,
                                       )
                                   },

                                  onWidthChange = { newWidth ->
                                       // 宽度变了，水平可拖动范围跟着变：超出的偏移要收回，
                                           // 否则卡片会有一部分跑到屏幕外。
                                           val screenWidth = resources.configuration.screenWidthDp
                                           val halfMargin = ((screenWidth - newWidth) / 2f).roundToInt().coerceAtLeast(0)
                                           uiState.value = uiState.value.copy(
                                               resizePreviewWidthDp = newWidth,
                                               floatingOffsetX = uiState.value.floatingOffsetX.coerceIn(-halfMargin, halfMargin),
                                           )
                                   },
                                   onBottomPaddingChange = { bottomEdited = true },
                                  onReset = { defaultHeight ->
                                       uiState.value = uiState.value.copy(
                                           resizePreviewHeightDp = defaultHeight,
                                           keyboardBottomPaddingDp = 0,
                                           stretchFactor = 1f
                                       )
                                   },
                                  onConfirm = { newHeight, newPadding, floatingMode, opacity ->
                                       // 先快照：写偏好会触发监听器，不能再读被监听器重载过的预览偏移。
                                       val preview = uiState.value
                                       val savedHeight = KeyboardHeightProfiles.save(
                                           this@XimeInputMethodService, floatingMode, screenIsLandscape,
                                           newHeight, effectiveScreenH,
                                       )
                                       val savedWidth = preview.resizePreviewWidthDp
                                           .takeIf { floatingMode && it > 0 } ?: preview.floatingWidthDp
                                       if (floatingMode) {
                                           SettingsPreferences.setFloatingWidthDp(this@XimeInputMethodService, savedWidth, screenIsLandscape)
                                           SettingsPreferences.setFloatingOffsetX(this@XimeInputMethodService, preview.floatingOffsetX, screenIsLandscape)
                                           SettingsPreferences.setFloatingOffsetY(this@XimeInputMethodService, preview.floatingOffsetY, screenIsLandscape)
                                       }
                                       if (!floatingMode) {
                                           if (bottomEdited) {
                                               SettingsPreferences.setKeyboardBottomAdjustmentDp(this@XimeInputMethodService, newPadding - defaultBottomPadding)
                                           }
                                           SettingsPreferences.setFixedHorizontalGeometry(this@XimeInputMethodService,
                                               preview.fixedWidthDp, preview.fixedOffsetX, screenIsLandscape)
                                       }
                                       val savedPadding = SettingsPreferences.getKeyboardBottomPaddingDp(this@XimeInputMethodService)
                                       commitResizeOpacity(floatingMode, screenIsLandscape, opacity)
                                       SettingsPreferences.setFloatingMode(this@XimeInputMethodService, floatingMode, screenIsLandscape)
                                       uiState.value = uiState.value.copy(
                                           showKeyboardResize = false,
                                           isFloatingMode = floatingMode,
                                           keyboardHeightDp = savedHeight,
                                           resizePreviewHeightDp = 0,
                                           keyboardBottomPaddingDp = savedPadding,
                                           floatingWidthDp = savedWidth,
                                           fixedWidthDp = preview.fixedWidthDp,
                                           fixedOffsetX = preview.fixedOffsetX,
                                           resizePreviewWidthDp = 0,
                                           floatingOffsetX = preview.floatingOffsetX,
                                           floatingOffsetY = preview.floatingOffsetY,
                                           keyboardOpacity = opacity,
                                       )
                                       // 不再重复 toggleFloatingMode；它会重新读取设置并覆盖刚确认的预览位置。
                                       refreshKeyboardGeometry()
                                       applyWindowBackground()
                                    },
                                    onCancel = { cancelKeyboardResize() },
                                    modifier = Modifier
                                       .fillMaxSize()
                              )
                           }
                            } else null
                            androidx.compose.runtime.CompositionLocalProvider(
                                com.kingzcheung.xime.ui.keyboard.LocalSplitKeyboardGap provides splitKeyboardGap,
                                com.kingzcheung.xime.ui.keyboard.LocalDockedPreeditBand provides (if (settingsPreviewEditor) null else dockedPreeditOverlayHost)) {
                            val sampleLayout = if (settingsPreviewEditor) remember(settingsExample, kbState.currentSchemaId, kbState.inputProfile) {
                                settingsExample.sampleLayout(kbState.inputProfile, kbState.currentSchemaId)
                            } else null
                            KeyboardView(
                                previewLetterLayout = sampleLayout != null,
                                inSettingsPreview = settingsPreviewEditor,
                                windowShown = backgroundMotionWindowShown.value,
                                topOverhangDp = if (state.isFloatingMode) rawStickerOverhangDp else dockedTopBandDp,
                                sharedBottomLiftSliderState = sharedBottomLiftSliderState,
                                systemBottomInsetDp = if (!state.isFloatingMode && !activeFloatingVoicePad && !handwritingExpanded) activeBottomDp else 0,
                                hardwareKeyboardConnected = hasHardwareKeyboard,
                                hardwareCandidateHighlight = if (hasHardwareKeyboard) keyRouter.hardwareCandidateSelection(
                                    candidateState.value, state.isAsciiMode || state.inputProfile.typesLettersDirectly,
                                    predictionManager.hasPendingPrediction) else null,
                                inputSessionManagedByHost = true,
                                resizeOverlay = resizeControls,
                                fixedBottomInsetDp = previewInsetDp,
                                fixedHeightRange = heightBounds,
                                dockTarget = if (state.isFloatingMode && !state.showKeyboardResize && !handwritingExpanded)
                                    resolveKeyboardDockTarget(inputWindowWidthDp, state) else null,
                                viewModel = keyboardViewModel,
                                state = if (sampleLayout == null) kbState else kbState.copy(currentSchemaId = sampleLayout,
                                    isAsciiMode = sampleLayout == com.kingzcheung.xime.settings.InputModes.ENGLISH ||
                                        (settingsExample == KeyboardPanelLaunch.Example.Letters && sampleLayout == kbState.currentSchemaId && kbState.isAsciiMode)),
                                candidateState = if (!settingsPreviewEditor) candidateState else remember(settingsExample) {
                                    mutableStateOf(when (settingsExample) {
                                        KeyboardPanelLaunch.Example.Candidates -> previewCandidates
                                        KeyboardPanelLaunch.Example.Associations -> CandidateState(associationCandidates = listOf("早上好", "下午好", "晚上好"))
                                        else -> CandidateState()
                                    })
                                },
                                predictionTransition = if (settingsPreviewEditor) null else predictionManager.transitionPending,
                                glideCandidatePreview = glideCandidatePreview,
                                glideRimePreview = glideRimePreview,
                                glideEnglishPreview = glideEnglishPreview,
                                voiceAmplitudeState = this@XimeInputMethodService.voiceAmplitudeState,
                                voiceSpectrumState = this@XimeInputMethodService.voiceSpectrumState,
                                callbacks = callbacks,
                                inlineSuggestions = if (settingsPreviewEditor) emptyList() else inlineSuggestionManager?.suggestions.orEmpty(),
                                // 悬浮透明度在卡片本身处理，宿主不再强制创建键盘大小的离屏缓冲。
                                // 固定键盘也只在半透明或挖中缝时才用离屏图：不透明时整块画进离屏图，按一个键、键帽动一帧，
                                // 渲染线程就要把整张键盘（平板 2800×752）重画一遍（11-13 平板 84 录的 Perfetto）。
                                modifier = if (state.isFloatingMode || state.showKeyboardResize) Modifier
                                    else Modifier.graphicsLayer {
                                        alpha = keyboardLayerOpacity
                                        compositingStrategy = com.kingzcheung.xime.ui.keyboard.dockedKeyboardCompositing(
                                            keyboardLayerOpacity, splitKeyboardGap.cutsKeyboard)
                                    },
                                // 非按键交互（符号/表情面板、菜单栏、候选栏按钮）的振动，
                                // 语义与按键按下反馈完全一致（模式/时长/振幅走同一配置）
                                onHapticFeedback = { feedbackManager.hapticFeedback(hapticView) },
                                onCardPositioned = { left: Int, top: Int, right: Int, bottom: Int ->
                                    if (!floatingDragging) {
                                        // 毛玻璃窗口只能是直角矩形，盖不住转过的卡片；转着时不放玻璃。
                                        keyboardGlassCard = if (state.isFloatingMode && com.kingzcheung.xime.ui.keyboard
                                                .isFloatingRotated(state.floatingRotation)) null
                                            else android.graphics.Rect(left, top, right, bottom)
                                        keyboardGlassCardOrigin = glassAnchorOrigin()
                                        updateKeyboardGlass()
                                    }
                                    if (!state.isFloatingMode) navigationStripCard.value = androidx.compose.ui.geometry.Rect(
                                        left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
                                    val cardHeightPx = bottom - top
                                    if (!handwritingExpanded && !state.isFloatingMode && !state.showKeyboardResize && cardHeightPx > 0) {
                                        val bounds = android.graphics.Rect(left, top, right, bottom)
                                        if (fixedCardBounds != bounds) {
                                            fixedCardBounds = bounds
                                            keyboardContainer.requestLayout()
                                            checkFixedKeyboardBottom(bottom, activeBottomDp + contentBottomPaddingDp)
                                        }
                                    }
                                    if (!handwritingExpanded && state.isFloatingMode && cardHeightPx > 0) {
                                        val bounds = android.graphics.Rect(left, top, right, bottom)
                                        if (!state.showKeyboardResize) {
                                            currentEffectiveKeyboardHeight = (cardHeightPx / density.density).roundToInt()
                                            currentFloatingCardHeightDp = currentEffectiveKeyboardHeight
                                            currentFloatingCardWidthDp = ((right - left) / density.density).roundToInt()
                                        }
                                        if (floatingCardBounds != bounds) {
                                            floatingCardBounds = bounds
                                            if (!state.showKeyboardResize && !floatingDragging) {
                                                keyboardContainer.requestLayout()
                                                window.window?.let(::checkImeWindowReachesScreenBottom)
                                            }
                                        }
                                    }
                                },
                                onCornerHandlesPositioned = { rects ->
                                    if (floatingCornerHandleBounds != rects) {
                                        floatingCornerHandleBounds = rects
                                        if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
                                    }
                                },
                                onFloatingDragStateChange = { dragging ->
                                    if (floatingDragging != dragging) {
                                        floatingDragging = dragging
                                        if (dragging) {
                                            // 悬浮拖动起手若存在关闭玻璃延后保留的模糊窗，需立即解除延后避免原地残留。
                                            if (deferGlassBlurUntilHidden && !glassConfig.enabled) {
                                                deferGlassBlurUntilHidden = false
                                            }
                                            updateKeyboardGlass()
                                        } else {
                                            floatingCardBounds?.let { b ->
                                                keyboardGlassCard = if (uiState.value.isFloatingMode && com.kingzcheung.xime.ui.keyboard
                                                        .isFloatingRotated(uiState.value.floatingRotation)) null
                                                    else android.graphics.Rect(b)
                                                keyboardGlassCardOrigin = glassAnchorOrigin()
                                            }
                                            updateKeyboardGlass()
                                            if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
                                        }
                                    }
                                },
                            )
                            }
                           }

                           }
                            val showSystemInsetCursor = com.kingzcheung.xime.ui.keyboard.shouldShowSystemInsetCursorStrip(
                                bottomLiftCursor = keyboardPrefs.bottomLiftCursor,
                                navBarHeightDp = navBarDp.value,
                                isFloatingMode = state.isFloatingMode,
                                activeFloatingVoicePad = activeFloatingVoicePad,
                                isCompact = state.isCompact,
                                voiceCollapsed = state.voiceCollapsed,
                                settingsPreviewEditor = settingsPreviewEditor,
                                showKeyboardResize = state.showKeyboardResize,
                                handwritingExpanded = handwritingExpanded,
                            )
                            if (showSystemInsetCursor) {
                                BottomLiftSystemInsetCursorStrip(
                                    heightDp = navBarDp,
                                    cursorEnabled = true,
                                    cursorLongPressSelectEnabled = keyboardPrefs.bottomLiftCursorLongPressSelect,
                                    showSliderOverlay = contentBottomPaddingDp <= 0,
                                    sliderState = sharedBottomLiftSliderState,
                                    iconColor = androidx.compose.ui.graphics.Color.Unspecified,
                                    accentColor = androidx.compose.ui.graphics.Color.Unspecified,
                                    onCursorMove = callbacks.onCursorMove,
                                    onLongPressSelectTriggered = callbacks.onBottomLiftDragSelectHaptic,
                                    showActionButtons = keyboardPrefs.bottomLiftActions &&
                                        contentBottomPaddingDp >= com.kingzcheung.xime.ui.keyboard.BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP,
                                )
                            }
                       }
                      }
                 }
             }
         } } }
        
        }
        keyboardContainer.addView(composeView)

        applyWindowBackground()

        return keyboardContainer
    }

    override fun onConfigureWindow(win: Window, isFullscreen: Boolean, isCandidatesOnly: Boolean) {
        win.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private var inputAreaHooked = false

    private fun findFullscreenArea(decorView: View?): View? {
        val id = resources.getIdentifier("fullscreenArea", "id", "android")
        return if (id != 0) decorView?.findViewById(id) else null
    }

    private fun ensureInputAreaFits(decorView: View? = window.window?.decorView) {
        val area = decorView?.findViewById<FrameLayout>(android.R.id.inputArea) ?: return
        val parent = area.parent as? android.view.ViewGroup
        if (parent != null) {
            if (parent.clipChildren) parent.clipChildren = false
            if (parent.clipToPadding) parent.clipToPadding = false
        }
        if (area.clipChildren) area.clipChildren = false
        if (area.clipToPadding) area.clipToPadding = false
        area.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        if (!isFullscreenMode) {
            findFullscreenArea(decorView)?.let { fs ->
                if (fs.visibility == View.INVISIBLE) fs.visibility = View.GONE
            }
        }
        val lp = area.layoutParams
        val isWeightFill = lp is android.widget.LinearLayout.LayoutParams && lp.height == 0 && lp.weight > 0f
        val shrunkBelowChild = ::keyboardContainer.isInitialized &&
            area.height > 0 && keyboardContainer.height > area.height
        val needsExpand = lp != null && lp.height != android.view.ViewGroup.LayoutParams.MATCH_PARENT && !isWeightFill
        if (needsExpand || shrunkBelowChild) {
            if (shrunkBelowChild) {
                val fsVis = findFullscreenArea(decorView)?.visibility
                FileLogger.w(TAG, "ensureInputAreaFits: areaH=${area.height} lpH=${lp?.height} kbH=${keyboardContainer.height} fsVis=$fsVis")
            }
            if (lp is android.widget.LinearLayout.LayoutParams) {
                if (shrunkBelowChild) {
                    lp.height = 0
                    lp.weight = 1f
                } else {
                    lp.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
                }
                area.layoutParams = lp
            } else if (lp != null) {
                lp.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
                area.layoutParams = lp
            }
            area.requestLayout()
        }
        if (!inputAreaHooked) {
            inputAreaHooked = true
            area.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
                val areaH = bottom - top
                val kbH = if (::keyboardContainer.isInitialized) keyboardContainer.height else 0
                val fs = findFullscreenArea(decorView)
                if ((kbH > areaH && areaH > 0) || (!isFullscreenMode && fs?.visibility == View.INVISIBLE)) {
                    v.post { ensureInputAreaFits(decorView) }
                }
            }
        }
    }

    override fun setInputView(view: View) {
        inputAreaHooked = false
        super.setInputView(view)
        try {
            ensureInputAreaFits()
            // 容器在 inputArea 内底部对齐（gravity BOTTOM）：
            // 容器物理高度 = Compose 内容总高，小于全屏窗口时若默认 top-left
            // 对齐会让键盘跑到屏顶。高度由 SideEffect 的 updateHeight 动态设置。
            view.updateLayoutParams<android.widget.FrameLayout.LayoutParams> {
                gravity = android.view.Gravity.BOTTOM
            }
            val state = uiState.value
            if (state.isFloatingMode || state.showKeyboardResize || state.isCompact) {
                view.updateLayoutParams<android.widget.FrameLayout.LayoutParams> {
                    height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
                }
            } else {
                // 首显前预设容器高度：容器初始 MATCH_PARENT（贴底 → 顶部 y=0）会让窗口
                // 第一次 traversal 的 onComputeInsets 报告"键盘占满全屏"，而 SideEffect 的
                // updateHeight 下一帧才生效；部分应用按首次 inset 布局后不再响应修正，
                // 输入框被顶到屏顶、与键盘间留大片空白（重进时容器已带正确高度故不复现）。
                // 按偏好高度预设首帧真实几何，之后仍由 SideEffect 统一维护。
                val density = resources.displayMetrics.density
                val activeBottomDp = keyboardBottomSpaceDp(state)
                val initialStyle = if (settingsPreviewEditor) null
                    else com.kingzcheung.xime.settings.KeyCustomStyleStore.load(this)
                val initialStickerOverhangDp = initialStyle?.requiredStickerTopOverhangDp() ?: 0
                val displayHeight = resolveKeyboardSize(resources.configuration.screenWidthDp,
                    resources.configuration.screenHeightDp, state.keyboardBottomPaddingDp + activeBottomDp, state).height
                val initialPreeditBandDp = if (settingsPreviewEditor || state.isFloatingMode || state.showKeyboardResize || state.isCompact || state.voiceCollapsed || initialStyle == null) 0 else {
                    val showPreview = SettingsPreferences.showPreeditPreview(this)
                    val inCandidateBar = showPreview && TerminalEditor.inputTextLocation(showPreview) {
                        SettingsPreferences.getInputTextLocation(this)
                    } == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR
                    val expandedPreedit = !showPreview && SettingsPreferences.showPreeditOnExpandedCandidates(this)
                    val pStyle = SettingsPreferences.preeditStyle(this)
                    val isLand = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    val offsetY = SettingsPreferences.preeditFloatingOffset(this, isLand).second
                    val barScale = com.kingzcheung.xime.ui.keyboard.candidateBarScale(
                        (state.fixedWidthDp.takeIf { it > 0 } ?: resources.configuration.screenWidthDp).toFloat(),
                        state.keyboardHeightDp.toFloat(),
                    )
                    val customPreeditStyle = if (pStyle == SettingsPreferences.PREEDIT_STYLE_BUBBLE) initialStyle.activeFloatingPreedit()
                        else initialStyle.activeDockedPreedit()
                    com.kingzcheung.xime.ui.keyboard.requiredPreeditTopBandDp(
                        showCodeInCandidateBar = inCandidateBar,
                        showExpandedCandidatePreedit = expandedPreedit,
                        preeditStyle = pStyle,
                        candidateTextSizeSp = SettingsPreferences.getCandidateTextSize(this).toFloat(),
                        customStyle = customPreeditStyle,
                        customTypoScale = initialStyle.activeTypography().preeditTextScale,
                        floatingOffsetYDp = offsetY,
                        candidateBarScale = barScale,
                    )
                }
                val initialMaxBandDp = (resources.configuration.screenHeightDp - displayHeight - state.keyboardBottomPaddingDp - activeBottomDp).coerceAtLeast(0)
                val initialOverhangDp = maxOf(initialStickerOverhangDp, initialPreeditBandDp).coerceAtMost(initialMaxBandDp)
                activeStickerOverhangDp = initialOverhangDp
                view.updateLayoutParams<android.widget.FrameLayout.LayoutParams> {
                    height = ((initialOverhangDp + displayHeight + state.keyboardBottomPaddingDp + activeBottomDp) * density).toInt()
                }
            }
        } catch (_: Exception) {}
    }
    
    // ── ActionExecutor 实现 ──

    override fun performEditorMenuAction(actionId: Int) {
        when (actionId) {
            android.R.id.undo, android.R.id.redo ->
                editorConnection()?.let { sendUndoShortcut(it, redo = actionId == android.R.id.redo) }
            // 手势的全选、复制、剪切、粘贴和编辑面板同一条路（同一个按键队列、同样的兜底）。
            android.R.id.selectAll -> schemaController.handleToolbarEditingAction("select_all")
            android.R.id.copy -> schemaController.handleToolbarEditingAction("copy")
            android.R.id.cut -> schemaController.handleToolbarEditingAction("cut")
            android.R.id.paste -> schemaController.handleToolbarEditingAction("paste")
            else -> editorConnection()?.performContextMenuAction(actionId)
        }
    }

    /** performContextMenuAction 对 undo 支持不一致，改用 Ctrl+Z / Ctrl+Shift+Z 键盘快捷键。 */
    internal fun sendUndoShortcut(connection: InputConnection, redo: Boolean) {
        // 终端里 Ctrl+Z 是挂起前台程序，不是撤销。
        if (isTerminalEditor()) return
        val now = SystemClock.uptimeMillis()
        val meta = KeyEvent.META_CTRL_ON or if (redo) KeyEvent.META_SHIFT_ON else 0
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z, 0, meta))
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_Z, 0, meta))
    }

    /** Shared by Compose, first-frame insets, resize entry/reset and mode changes. */
    internal fun resolveKeyboardSize(
        availableWidthDp: Int,
        hostHeightDp: Int,
        bottomSpaceDp: Int,
        state: InputUIState = uiState.value,
        floating: Boolean = state.isFloatingMode,
        reset: Boolean = false,
    ): ProtectedKeyboardSize {
        val config = resources.configuration
        val landscape = isScreenLandscape()
        val preview = state.showKeyboardResize && !reset
        val height = if (preview && state.resizePreviewHeightDp > 0) state.resizePreviewHeightDp else
            if (floating && !reset && state.clipboardSearchFloatingHeightDp > 0) state.clipboardSearchFloatingHeightDp else
            if (reset) SettingsPreferences.getDefaultKeyboardHeightDp(this, landscape)
            else KeyboardHeightProfiles.selected(this, floating, landscape, hostHeightDp)
        // 悬浮：已存或预览中的高度可以低到方形吸附点（默认高度已在 KeyboardHeightProfiles 里按默认下限夹过）。
        val heightBounds = if (floating)
            com.kingzcheung.xime.ui.keyboard.floatingStoredHeightBounds(hostHeightDp, landscape)
            else KeyboardHeightProfiles.fixedBounds(this, landscape)
        val savedWidth = if (reset) 0 else if (floating)
            (state.resizePreviewWidthDp.takeIf { preview && it > 0 } ?: state.floatingWidthDp)
            else state.fixedWidthDp
        val width = savedWidth.takeIf { it > 0 } ?: if (floating)
            com.kingzcheung.xime.ui.keyboard.resolvedFloatingWidth(
                availableWidthDp, config.screenHeightDp, height, maxOf(config.screenWidthDp, config.screenHeightDp),
                state.inputProfile.layout.kind in setOf(com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC,
                    com.kingzcheung.xime.settings.LayoutKind.MERGED), 0,
            ) else availableWidthDp
        // Fixed mode's configuration height already describes its usable viewport.
        // Resize overlays use a taller host, but must not change the default budget.
        val availableHeight = (if (floating) hostHeightDp - bottomSpaceDp - resources.configuration.floatingFooterHeightDp
            else config.screenHeightDp - (if (reset) 0 else state.keyboardBottomPaddingDp)).coerceAtLeast(1)
        val maximumHeight = heightBounds.last.coerceAtMost(availableHeight)
        val minHeight = heightBounds.first.coerceAtMost(maximumHeight)
        val requestedHeight = height.coerceIn(minHeight..maximumHeight)
        val split = splitKeyboardActive(state)
        val physicalMetrics = keyboardPhysicalMetrics(this, window.window?.decorView?.display)
        val splitGap = if (split) com.kingzcheung.xime.ui.keyboard.SplitKeyboardGeometry.resolvedGap(
            SettingsPreferences.getSplitGapFraction(this, landscape), availableWidthDp.toFloat(),
            com.kingzcheung.xime.ui.keyboard.SplitKeyboardGeometry.gutterDp(floating),
            physicalMetrics?.dpFromMillimeters(com.kingzcheung.xime.ui.keyboard.CALIBRATED_QWERTY_PITCH_MM)) else 0.1f
        val protected = protectKeyboardSize(
            availableWidthDp, if (split) availableWidthDp else width, requestedHeight,
            if (reset) 0 else if (floating) state.floatingOffsetX else state.fixedOffsetX,
            KeyboardAspectLimits.forLayout(state.inputProfile.layout.kind, split, splitGap),
            customSize = !reset && (preview || savedWidth > 0 || KeyboardHeightProfiles.hasSavedHeight(this, floating, landscape)),
            letterDefaults = letterKeyboardDefaults(state.inputProfile, availableHeight, state.isAsciiMode, floating,
                split = split,
                physicalMetrics = physicalMetrics,
                maximumHeightDp = maximumHeight,
                preferredHeightDp = requestedHeight.takeIf { !floating && !landscape }),
        )
        // 分体两半贴住左右边：宽度占满、无水平偏移；保存的非分体宽度不受影响（固定中文九键分体同理，高度仍按九键保护）。
        return if (split || splitFullWidthActive(state, floating)) protected.copy(width = availableWidthDp, offsetX = 0) else protected
    }

    /** Both the restore operation and its preview resolve the saved fixed geometry here. */
    private fun resolveFixedKeyboardRestore(
        availableWidthDp: Int, state: InputUIState,
    ): Pair<InputUIState, ProtectedKeyboardSize> {
        val config = resources.configuration
        val landscape = isScreenLandscape()
        val fixed = state.copy(showKeyboardResize = false, isFloatingMode = false,
            fixedWidthDp = SettingsPreferences.getFixedWidthDp(this, landscape),
            fixedOffsetX = SettingsPreferences.getFixedOffsetX(this, landscape))
        val bottom = keyboardBottomSpaceDp(fixed)
        return fixed to resolveKeyboardSize(availableWidthDp, config.screenHeightDp,
            fixed.keyboardBottomPaddingDp + bottom, fixed, floating = false)
    }

    /** Destination after docking settles, including tools that remain open in fixed mode. */
    internal fun resolveKeyboardDockTarget(
        availableWidthDp: Int, state: InputUIState = uiState.value,
    ): KeyboardDockTarget {
        val (fixed, normal) = resolveFixedKeyboardRestore(availableWidthDp, state)
        val page = keyboardViewModel.page.value
        val bottom = keyboardBottomSpaceDp(fixed)
        val clipboardBottom = fixedClipboardBottomDp(bottom, tryGetVisibleNavBarHeightDp(this, window.window)) +
            fixed.keyboardBottomPaddingDp
        // 和窗口高度同一口径：开着菜单等面板时工具面板、翻译栏仍在候选栏上面。
        val toolExtra = com.kingzcheung.xime.ui.keyboard.toolPanelExtraHeight(
            fixed.toolPanelVisible, fixed.toolPanelDisplay,
            com.kingzcheung.xime.ui.keyboard.toolPanelCompact(normal.height, resources.configuration.screenHeightDp - clipboardBottom))
        val contentHeight = if (clipboardPanelCanExpand(page, false, fixed.isCompact) && fixed.clipboardImagesExpanded)
            clipboardPanelBounds(normal.height, resources.configuration.screenHeightDp, clipboardBottom + toolExtra).expanded
            else normal.height
        return KeyboardDockTarget(normal.width, contentHeight + toolExtra, normal.offsetX,
            fixed.keyboardBottomPaddingDp, bottom)
    }

    private var rotatedTouchKey: Pair<android.graphics.Rect, Float>? = null
    private val rotatedTouchCache = android.graphics.Region()

    /** 转过的悬浮卡片的触摸区域（横条近似）；同一卡片和角度直接复用。 */
    private fun rotatedTouchRegion(card: android.graphics.Rect, degrees: Float): android.graphics.Region {
        val key = android.graphics.Rect(card) to degrees
        if (rotatedTouchKey == key) return rotatedTouchCache
        rotatedTouchCache.setEmpty()
        com.kingzcheung.xime.ui.keyboard.floatingRotatedTouchStrips(com.kingzcheung.xime.ui.keyboard.ResizeRect(
            card.left.toFloat(), card.top.toFloat(), card.right.toFloat(), card.bottom.toFloat()), degrees).forEach {
            rotatedTouchCache.op(kotlin.math.floor(it.left).toInt(), kotlin.math.floor(it.top).toInt(),
                kotlin.math.ceil(it.right).toInt(), kotlin.math.ceil(it.bottom).toInt(), android.graphics.Region.Op.UNION)
        }
        rotatedTouchKey = key
        return rotatedTouchCache
    }

    /** 调节界面里从固定拖成悬浮时，悬浮卡片会落到的矩形（宿主 px）；与 restoreKeyboardDisplayMode(true) 同一套尺寸和位置。 */
    private fun resolveFloatingSwitchRect(hostWidthPx: Float, hostHeightPx: Float, navBarDp: Int): com.kingzcheung.xime.ui.keyboard.ResizeRect {
        val landscape = isScreenLandscape()
        val density = resources.displayMetrics.density
        val hostHeight = ((resources.displayMetrics.heightPixels / density).roundToInt() -
            tryGetStatusBarHeightDp(this, window.window)).coerceAtLeast(1)
        val minBottom = maxOf(navBarDp, floatingMinimumBottomDp())
        val size = resolveKeyboardSize((hostWidthPx / density).roundToInt().coerceAtLeast(1), hostHeight, minBottom,
            uiState.value.copy(showKeyboardResize = false,
                floatingWidthDp = SettingsPreferences.getFloatingWidthDp(this, landscape),
                fixedWidthDp = SettingsPreferences.getFixedWidthDp(this, landscape)),
            floating = true)
        return com.kingzcheung.xime.ui.keyboard.floatingCardRect(hostWidthPx, hostHeightPx, size.width * density,
            (size.height + resources.configuration.floatingFooterHeightDp) * density,
            SettingsPreferences.getFloatingOffsetX(this, landscape) * density,
            SettingsPreferences.getFloatingOffsetY(this, landscape, suggestedBottomDp()) * density, minBottom * density)
    }

    /** 读取目标模式的尺寸；恢复固定时透明度归零，保留各模式的位置。 */
    internal fun restoreKeyboardDisplayMode(enabled: Boolean, navBarDp: Int = 0, persist: Boolean = true) {
        val config = resources.configuration
        val landscape = isScreenLandscape()
        val before = uiState.value
        val restoringFixed = before.isFloatingMode && !enabled
        val hostHeight = ((resources.displayMetrics.heightPixels / resources.displayMetrics.density).roundToInt() -
            tryGetStatusBarHeightDp(this, window.window)).coerceAtLeast(1)
        val savedWidth = SettingsPreferences.getFloatingWidthDp(this, landscape)
        val savedFixedWidth = SettingsPreferences.getFixedWidthDp(this, landscape)
        val savedX = SettingsPreferences.getFloatingOffsetX(this, landscape)
        val savedY = SettingsPreferences.getFloatingOffsetY(this, landscape, suggestedBottomDp())
        val availableWidth = if (::keyboardContainer.isInitialized)
            (keyboardContainer.width / resources.displayMetrics.density).roundToInt().takeIf { it > 0 }
                ?: config.screenWidthDp else config.screenWidthDp
        val fixedRestore = if (!enabled) resolveFixedKeyboardRestore(availableWidth, before) else null
        val targetSize = fixedRestore?.second ?: resolveKeyboardSize(availableWidth,
            if (enabled || before.showKeyboardResize) hostHeight else config.screenHeightDp,
            if (enabled) maxOf(navBarDp, floatingMinimumBottomDp())
            else before.keyboardBottomPaddingDp +
                imeBottomSpaceDp(fixedBottomInsetPxState.value, resources.displayMetrics.density),
            before.copy(showKeyboardResize = false, floatingWidthDp = savedWidth, fixedWidthDp = savedFixedWidth),
            floating = enabled)
        val targetHeight = targetSize.height
        if (persist) SettingsPreferences.setFloatingMode(this, enabled, landscape)
        uiState.value = uiState.value.copy(
            isFloatingMode = enabled,
            keyboardOpacity = (if (before.showKeyboardResize) resizeOpacityDrafts[enabled] else null)
                ?: SettingsPreferences.getKeyboardOpacity(this, enabled, landscape),
            keyboardHeightDp = targetHeight,
            resizePreviewHeightDp = if (before.showKeyboardResize) targetHeight else 0,
            resizePreviewWidthDp = if (before.showKeyboardResize && enabled) targetSize.width else 0,
            floatingWidthDp = savedWidth,
            fixedWidthDp = if (before.showKeyboardResize && !enabled) targetSize.width
                else fixedRestore?.first?.fixedWidthDp ?: savedFixedWidth,
            fixedOffsetX = fixedRestore?.first?.fixedOffsetX ?: SettingsPreferences.getFixedOffsetX(this, landscape),
            floatingOffsetX = savedX,
            floatingOffsetY = savedY,
            floatingRotation = SettingsPreferences.getFloatingRotation(this, landscape),
        )
        if (enabled) closeToolPanel()
        refreshKeyboardGeometry()
        applyWindowBackground()
    }

    /**
     * 调节里调过、还没确认的透明度，键 = 是否悬浮。调节里切到另一种模式再切回来，滑条回到刚才调的值；
     * 确认时调过的每种模式都存下（最后停的那种用确认时的值），取消就丢掉。
     */
    internal val resizeOpacityDrafts = HashMap<Boolean, Float>(2)

    private fun commitResizeOpacity(floating: Boolean, landscape: Boolean, opacity: Float) {
        resizeOpacityDrafts[floating] = opacity
        for ((mode, value) in resizeOpacityDrafts) SettingsPreferences.setKeyboardOpacity(this, mode, landscape, value)
        resizeOpacityDrafts.clear()
    }

    internal fun cancelKeyboardResize() {
        if (!uiState.value.showKeyboardResize) return
        resizeOpacityDrafts.clear()
        SettingsPreferences.setSplitKeyboardEnabled(this, uiState.value.resizeInitialSplit)
        val isLandscape = isScreenLandscape()
        uiState.value = uiState.value.copy(
            showKeyboardResize = false,
            isFloatingMode = uiState.value.resizeInitialFloating,
            floatingOffsetX = uiState.value.resizeInitialX,
            floatingOffsetY = uiState.value.resizeInitialY,
            fixedWidthDp = SettingsPreferences.getFixedWidthDp(this, isLandscape),
            fixedOffsetX = SettingsPreferences.getFixedOffsetX(this, isLandscape),
            resizePreviewWidthDp = 0,
            resizePreviewHeightDp = 0,
            keyboardHeightDp = KeyboardHeightProfiles.selected(
                this, uiState.value.resizeInitialFloating, isLandscape,
                ((resources.displayMetrics.heightPixels / resources.displayMetrics.density).roundToInt() -
                    tryGetStatusBarHeightDp(this, window.window)).coerceAtLeast(1),
            ),
            keyboardBottomPaddingDp = SettingsPreferences.getKeyboardBottomPaddingDp(this),
            keyboardOpacity = SettingsPreferences.getKeyboardOpacity(this, uiState.value.resizeInitialFloating, isLandscape),
        )
        refreshKeyboardGeometry()
    }

    /** 模式变化立即撤销旧卡片的高度/触摸区域，避免宿主缓存上一帧的浮动留白。 */
    internal fun refreshKeyboardGeometry() {
        if (!uiState.value.isFloatingMode) floatingDragging = false
        floatingCardBounds = null
        fixedCardBounds = null
        dockedPreeditOverlayHost.clear()
        clearHardwareSurfaceBounds()
        currentResolvedKeyboardSize = null
        currentFloatingCardHeightDp = 0
        currentEffectiveKeyboardHeight = 0
        if (::keyboardContainer.isInitialized) {
            val state = uiState.value
            val config = resources.configuration
            val screenHeight = config.screenHeightDp
            val activeBottom = keyboardBottomSpaceDp(state)
            if (state.isFloatingMode || state.showKeyboardResize || state.isCompact) {
                keyboardContainer.updateMatchParentHeight()
            } else {
                val content = resolveKeyboardSize(config.screenWidthDp, screenHeight,
                    state.keyboardBottomPaddingDp + activeBottom, state).height
                keyboardContainer.updateHeight(activeStickerOverhangDp + content + state.keyboardBottomPaddingDp + activeBottom)
            }
            keyboardContainer.requestLayout()
        }
        window.window?.decorView?.requestApplyInsets()
    }

    private val hardwareLanguageShortcuts = HardwareLanguageShortcuts()

    /** 只按着 Alt 时这个键在本机键盘布局里打出的字（没有就是 null）；普通电脑键盘的 Alt+字母没有字。 */
    private fun altLayerChar(e: KeyEvent): Char? {
        if (!e.isAltPressed || e.isCtrlPressed || e.isMetaPressed) return null
        val code = runCatching { e.getUnicodeChar(e.metaState) }.getOrDefault(0)
        if (code == 0 || code and KeyCharacterMap.COMBINING_ACCENT != 0) return null
        return code.toChar().takeUnless { it.isISOControl() || it.isWhitespace() }
    }
    private var clipboardRestoreCompact = false
    private var microphoneRestoreCompact = false
    private var symbolRestoreCompact = false
    private val clipboardNavigationKeys = mutableSetOf<Int>()
    private val hardwareCandidateNavigationKeys = mutableSetOf<Int>()
    /** Shift 加数字或空格已用来选候选（上屏英文）的键，松开时一并吞掉。 */
    private val glossShiftKeys = mutableSetOf<Int>()
    /** 实体键盘 Ctrl+回车、Shift+回车按下时已处理，抬起也不再交给应用。 */
    private val ctrlEnterKeys = mutableSetOf<Int>()
    private val clipboardKeyboard = com.kingzcheung.xime.clipboard.ClipboardKeyboardNavigation {
        keyboardViewModel.leaveClipboard()
        if (clipboardRestoreCompact) collapseScreenKeyboardToHardwareToolbar()
        clipboardRestoreCompact = false
    }

    private fun handleHardwareTool(tool: HardwareToolShortcut) {
        when (tool) {
            HardwareToolShortcut.PUNCTUATION -> {
                if (inputReadiness.ticket() != null) sessionController.togglePunctuationWidth(notifyAscii = true)
            }
            HardwareToolShortcut.CLIPBOARD -> {
                val route = (keyboardViewModel.page.value as? KeyboardPage.Overlay)?.route
                if (route is OverlayRoute.Clipboard) clipboardKeyboard.close()
                else {
                    clipboardRestoreCompact = uiState.value.isCompact
                    clipboardKeyboard.open()
                    showScreenKeyboardFromHardware(OverlayRoute.Clipboard())
                }
            }
            HardwareToolShortcut.SYMBOL -> {
                // 再按一次 SYM 收起；打开前是浮条就回到浮条。
                if ((keyboardViewModel.page.value as? KeyboardPage.Overlay)?.route is OverlayRoute.Symbol) {
                    keyboardViewModel.closeOverlay()
                    if (symbolRestoreCompact) collapseScreenKeyboardToHardwareToolbar()
                    symbolRestoreCompact = false
                } else {
                    symbolRestoreCompact = uiState.value.isCompact
                    showScreenKeyboardFromHardware(OverlayRoute.Symbol)
                }
            }
            HardwareToolShortcut.MICROPHONE -> {
                if (uiState.value.isCompact) {
                    toggleHardwareMicrophoneInPlace()
                } else if (uiState.value.isVoiceMode) {
                    endVoiceSession()
                    if (microphoneRestoreCompact) collapseScreenKeyboardToHardwareToolbar()
                    microphoneRestoreCompact = false
                } else if (!uiState.value.isSttEnabled) {
                    android.widget.Toast.makeText(this, "请先在设置中启用语音输入", android.widget.Toast.LENGTH_SHORT).show()
                } else if (editorInputPolicy.field.blocksVoice) {
                    android.widget.Toast.makeText(this, "当前输入框不支持语音输入", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    microphoneRestoreCompact = false
                    keyboardCallbacks?.onVoiceStickyToggle?.invoke()
                }
            }
        }
    }

    /** 浮条上的麦克风：只切换语音会话，不展开屏幕键盘。 */
    private fun toggleHardwareMicrophoneInPlace() {
        cancelRightAltVoiceHold(stopActiveVoice = false)
        if (uiState.value.isVoiceMode) {
            endVoiceSession()
            microphoneRestoreCompact = false
        } else if (!uiState.value.isSttEnabled) {
            android.widget.Toast.makeText(this, "请先在设置中启用语音输入", android.widget.Toast.LENGTH_SHORT).show()
        } else if (editorInputPolicy.field.blocksVoice) {
            android.widget.Toast.makeText(this, "当前输入框不支持语音输入", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            microphoneRestoreCompact = true
            keyboardCallbacks?.onVoiceStickyToggle?.invoke()
        }
    }

    private fun cancelRightAltVoiceHold(stopActiveVoice: Boolean) {
        rightAltVoiceJob?.cancel()
        rightAltVoiceJob = null
        rightAltPressed = false
        rightAltComboUsed = false
        if (rightAltVoiceStarted) {
            rightAltVoiceStarted = false
            if (stopActiveVoice && uiState.value.isVoiceMode) {
                endVoiceSession()
                microphoneRestoreCompact = false
            }
        }
    }

    /** 引擎换方案后的回调（见 onCreate）：键盘开着时给新方案补读，活在 IO 线程做。 */
    private val schemaSwitchPrefetch: (String) -> Unit = { schemaId ->
        DictionaryPrefetch.onSchemaSwitched(this, serviceScope, rimeEngine, schemaId)
    }

    private var hardwareCursorImmediateOnly = false
    private var cursorLinePending = false
    // 移光标开始时要一次输入框排版；实体键盘模式已常驻监听，等下一次更新即可。输入法内部输入框不向宿主要。
    private val cursorLineRequester: () -> Unit = {
        val connection = currentInputConnection
        if (connection != null && !uiState.value.inputTarget.isInternal) {
            cursorLinePending = true
            if (!hasHardwareKeyboard && !requestLineLayout(connection)) cursorLinePending = false
        }
    }
    private fun switchHardwareLanguage(mode: com.kingzcheung.xime.settings.LanguageSwitchMode? = null) {
        keyboardViewModel.resetShift()
        keyRouter.handleKeyPress("ime_switch", uiState.value.isAsciiMode, languageSwitchMode = mode)
    }

    /**
     * 实体键盘 Shift 是否按住，以每个按键事件自带的修饰键为准（11-04 平板：候选一直 south 在前，空格和点「南 south」
     * 都上屏英文）。只在 Shift 按下、抬起时记一次的话，抬起没送到这里（游戏直通、设置预览、焦点切走）就一直算按住。
     * Shift 按下只在有实体键盘时算；其余按键（含另一个 Shift 抬起）照事件里的 isShiftPressed 改正。
     */
    private fun syncPhysicalShift(keyCode: Int, event: KeyEvent?, down: Boolean) {
        val e = event ?: return
        val shiftKey = keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT
        val held = hasHardwareKeyboard && (if (shiftKey && down) true else e.isShiftPressed)
        if (com.kingzcheung.xime.gloss.CandidateGlossary.physicalShiftHeld.value != held) {
            com.kingzcheung.xime.gloss.CandidateGlossary.physicalShiftHeld.value = held
        }
    }

    /**
     * 实体键盘打注音（大千）时交给按键队列的键（见 ImeKeyRouter.routeZhuyinHardwareKey）：数字行和 , . / ; -，以及空格。
     * 声调键（3 4 6 7）和空格只在打字中接，没在打字时照旧是数字、空格。
     */
    private fun zhuyinHardwareKey(keyCode: Int, e: KeyEvent): Boolean {
        if (e.isShiftPressed || e.isCtrlPressed || e.isAltPressed || e.isMetaPressed || e.repeatCount > 0) return false
        val state = uiState.value
        if (state.isAsciiMode || state.inputProfile.scheme != com.kingzcheung.xime.settings.InputScheme.ZHUYIN) return false
        val code = when (keyCode) {
            KeyEvent.KEYCODE_SPACE -> ' '
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_PERIOD,
            KeyEvent.KEYCODE_SLASH, KeyEvent.KEYCODE_SEMICOLON, KeyEvent.KEYCODE_MINUS ->
                keyCodeToKey(keyCode, false)?.singleOrNull() ?: return false
            else -> return false
        }
        return !ZhuyinKeys.isTone(code) || keyRouter.hardwareComposing()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        noteTypedHardwareKeyboard(keyCode, event)
        syncPhysicalShift(keyCode, event, down = true)
        if (settingsPreviewEditor) {
            if (keyCode == KeyEvent.KEYCODE_BACK) return true
            return if (event?.isSystem == true) super.onKeyDown(keyCode, event) else true
        }
        if (hardwareGamePassthrough) return super.onKeyDown(keyCode, event)
        // 记下用实体键盘打字的应用，设置 › 物理键盘 里给这个应用单独开直通（#265）。
        if (hasHardwareKeyboard && event != null && event.deviceId != android.view.KeyCharacterMap.VIRTUAL_KEYBOARD) {
            currentInputEditorInfo?.packageName?.takeIf { it != packageName && it != hardwareLastNotedPackage }?.let {
                hardwareLastNotedPackage = it
                com.kingzcheung.xime.settings.HardwareKeyboardPreferences.noteLastApp(this, it)
            }
        }
        event?.let { hardwareCapsLockState.value = it.isCapsLockOn }
        if (hasHardwareKeyboard) event?.let { feedbackManager.playHardwareKeySound(it) }
        if (uiState.value.inputTarget is InputTarget.QuickSend && keyCode in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            keyRouter.handleKeyPress("enter", event?.isShiftPressed == true)
            return true
        }
        if (uiState.value.showQuickSendForm && keyCode in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE)) {
            event?.startTracking()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK &&
            (keyboardViewModel.page.value is KeyboardPage.Overlay || compositionEditHost.hasActiveEditor ||
                keyboardViewModel.candidatePageExpanded.value ||
                uiState.value.showKeyboardResize || uiState.value.handwritingExpanded || uiState.value.clipboardSearchVisible ||
                (hasHardwareKeyboard && hardwareKeyboardDisplay.screenKeyboardRequested))) {
            event?.startTracking()
            return true
        }
        val e = event ?: return super.onKeyDown(keyCode, event)
        // 没接实体键盘时的 Ctrl+字母（XposedEdge 等手势工具的复制、粘贴、全选、撤销）：交给应用，不打成字母（用户 11-21）。
        if (passesInjectedShortcutToApp(hasHardwareKeyboard, e.isCtrlPressed, e.isAltPressed, e.isMetaPressed)) {
            if (isHardwarePasteShortcut(keyCode, e.isCtrlPressed, e.isAltPressed, e.isMetaPressed, e.repeatCount) &&
                !isTerminalEditor()) hideClipboardSuggestionsAfterPaste()
            return super.onKeyDown(keyCode, event)
        }
        if (hasHardwareKeyboard) {
            // 右 Alt 按住说话（260ms 防误触阈值）：短按或配合其他按键组合立即取消，松开自动结束并上屏。
            if (keyCode == KeyEvent.KEYCODE_ALT_RIGHT && uiState.value.hardwareOptions.rightAltVoiceHold) {
                if (e.repeatCount > 0) return rightAltVoiceStarted
                if (!e.isCtrlPressed && !e.isMetaPressed && !e.isShiftPressed && !rightAltPressed) {
                    rightAltPressed = true
                    rightAltComboUsed = false
                    rightAltVoiceStarted = false
                    rightAltVoiceJob?.cancel()
                    rightAltVoiceJob = serviceScope.launch {
                        kotlinx.coroutines.delay(RIGHT_ALT_VOICE_HOLD_MS)
                        if (rightAltPressed && !rightAltComboUsed && !uiState.value.isVoiceMode && !hardwareGamePassthrough) {
                            if (!uiState.value.isSttEnabled) {
                                android.widget.Toast.makeText(this@XimeInputMethodService, "请先在设置中启用语音输入", android.widget.Toast.LENGTH_SHORT).show()
                            } else if (editorInputPolicy.field.blocksVoice) {
                                android.widget.Toast.makeText(this@XimeInputMethodService, "当前输入框不支持语音输入", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                runAfterCommittingFirstCandidate {
                                    if (rightAltPressed && !rightAltComboUsed && !uiState.value.isVoiceMode &&
                                        !hardwareGamePassthrough && !editorInputPolicy.field.blocksVoice
                                    ) {
                                        rightAltVoiceStarted = true
                                        microphoneRestoreCompact = true
                                        hardwareToolbarWakeToken.value++
                                        keyboardCallbacks?.onVoiceStickyToggle?.invoke()
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (rightAltPressed && keyCode != KeyEvent.KEYCODE_ALT_RIGHT) {
                if (keyCode == KeyEvent.KEYCODE_ESCAPE && rightAltVoiceStarted) {
                    cancelRightAltVoiceHold(stopActiveVoice = false)
                    if (uiState.value.isVoiceMode) {
                        cancelVoiceSession()
                        microphoneRestoreCompact = false
                    }
                    return true
                }
                rightAltComboUsed = true
                rightAltVoiceJob?.cancel()
                rightAltVoiceJob = null
            }
            // 同窗口浮层（剪贴板/常用语、表情）打开时，按 Esc 直接关闭浮层。
            if (keyCode == KeyEvent.KEYCODE_ESCAPE && uiState.value.isCompact && hardwarePopoverBounds != null && !uiState.value.isVoiceMode) {
                hardwareToolbarShowToken.value++
                return true
            }
            // Shift 单击切语言时这个键会被下面的快捷键吞掉，按住状态要先记下。
            // 全键盘手机的 Alt 数字层（Titan 2：Alt+字母 = 数字）：打字中按出数字就和数字键一样选候选（GitHub #295）。
            val altChar = altLayerChar(e)
            val altDigit = altChar.takeIf { it in '0'..'9' && keyCode !in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 }
                ?.let { KeyEvent.KEYCODE_0 + (it - '0') }
            if (altDigit != null && keyRouter.hardwareComposing() && keyRouter.handleHardwareCandidateKey(altDigit,
                    KeyEvent(e.downTime, e.eventTime, e.action, altDigit, e.repeatCount))) {
                hardwareCandidateNavigationKeys += keyCode
                return true
            }
            val shortcut = hardwareLanguageShortcuts.down(keyCode, e.eventTime, e.repeatCount,
                e.isCtrlPressed, e.isAltPressed, e.isMetaPressed, e.isShiftPressed, uiState.value.hardwareOptions,
                altTypesChar = altChar != null)
            shortcut.switchMode?.let { switchHardwareLanguage(it) }
            shortcut.tool?.let { handleHardwareTool(it) }
            if (shortcut.consume) return true
            // 实体键盘 Ctrl+回车：和屏幕上按住 !@# 点回车同一条规则，发送（终端照旧交给终端）。
            // 属于「工具快捷键」，关掉后交给应用。
            if (uiState.value.hardwareOptions.toolShortcuts &&
                (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) && e.isCtrlPressed &&
                !e.isAltPressed && !e.isMetaPressed && !e.isShiftPressed && !isTerminalEditor()) {
                if (e.repeatCount == 0) ctrlEnter()
                ctrlEnterKeys += keyCode
                return true
            }
            // 实体键盘 Shift+回车：和屏幕上按住 Shift 点回车同一条规则，换行。终端、打字中（回车上屏编码、选中的候选）照旧。
            if ((keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) && e.isShiftPressed &&
                !e.isAltPressed && !e.isMetaPressed && !e.isCtrlPressed && !isTerminalEditor() && !enterStaysPlain()) {
                shiftEnter()
                ctrlEnterKeys += keyCode
                return true
            }
            val continuingCandidatePress = e.repeatCount > 0 && hardwareCandidateNavigationKeys.contains(keyCode)
            if ((e.isCtrlPressed || e.isAltPressed || e.isMetaPressed) && !continuingCandidatePress && !isHardwareArrow(keyCode)) {
                // 实体键盘 Ctrl+V 交给应用粘贴，剪贴板胶囊跟着收起；终端里 Ctrl+V 是终端自己的键，不算粘贴。
                if (isHardwarePasteShortcut(keyCode, e.isCtrlPressed, e.isAltPressed, e.isMetaPressed, e.repeatCount) &&
                    !isTerminalEditor()) hideClipboardSuggestionsAfterPaste()
                return super.onKeyDown(keyCode, event)
            }
            // 按住 Shift：候选栏中英对调；Shift 加数字或空格选候选时上屏英文（只在释义词典生效时接管）。
            if (keyCode != KeyEvent.KEYCODE_SHIFT_LEFT && keyCode != KeyEvent.KEYCODE_SHIFT_RIGHT &&
                e.isShiftPressed && e.repeatCount == 0 && keyRouter.selectHardwareCandidateWithShift(keyCode)) {
                glossShiftKeys += keyCode
                return true
            }
            val clipboardRoute = (keyboardViewModel.page.value as? KeyboardPage.Overlay)?.route as? OverlayRoute.Clipboard
            val clipboardOpen = clipboardRoute != null
            if (clipboardKeyboard.active && !clipboardOpen) clipboardKeyboard.reset()
            if (clipboardNavigationKeys.contains(keyCode) && e.repeatCount > 0 && !clipboardOpen) return true
            if (clipboardOpen && clipboardKeyboard.active) {
                val action = when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> com.kingzcheung.xime.clipboard.ClipboardNavigation.LEFT
                    KeyEvent.KEYCODE_DPAD_RIGHT -> com.kingzcheung.xime.clipboard.ClipboardNavigation.RIGHT
                    KeyEvent.KEYCODE_DPAD_UP -> com.kingzcheung.xime.clipboard.ClipboardNavigation.UP
                    KeyEvent.KEYCODE_DPAD_DOWN -> com.kingzcheung.xime.clipboard.ClipboardNavigation.DOWN
                    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> com.kingzcheung.xime.clipboard.ClipboardNavigation.CONFIRM
                    KeyEvent.KEYCODE_ESCAPE -> com.kingzcheung.xime.clipboard.ClipboardNavigation.CANCEL
                    KeyEvent.KEYCODE_SPACE -> com.kingzcheung.xime.clipboard.ClipboardNavigation.MENU
                    KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_DEL -> com.kingzcheung.xime.clipboard.ClipboardNavigation.DELETE
                    else -> null
                }
                if (action != null) {
                    clipboardNavigationKeys += keyCode
                    if (e.repeatCount == 0 || action !in listOf(com.kingzcheung.xime.clipboard.ClipboardNavigation.CONFIRM,
                            com.kingzcheung.xime.clipboard.ClipboardNavigation.CANCEL, com.kingzcheung.xime.clipboard.ClipboardNavigation.MENU,
                            com.kingzcheung.xime.clipboard.ClipboardNavigation.DELETE)) clipboardKeyboard.dispatch(action)
                    return true
                }
            }
            // Back to the physical keyboard after expanding the on-screen one: collapse it to the
            // toolbar on the first typed character, so it stops covering the app.
            if (hardwareKeyboardDisplay.screenKeyboardRequested && !clipboardOpen &&
                keyCodeToKey(keyCode, e.isShiftPressed) != null && keyCode != KeyEvent.KEYCODE_SPACE) {
                collapseScreenKeyboardToHardwareToolbar()
            }
            // Typing after a dismissed input view must restore its surface without
            // requiring the user to refocus the editor. Esc itself stays inside IME.
            if (!isInputViewShown && currentInputConnection != null &&
                (keyCodeToKey(keyCode, e.isShiftPressed) != null || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                requestShowSelf(0)
            }
            // 实体键盘打注音（大千）：数字行、, . / ; - 是注音键，空格跟在音节后面是第一声（jp4wu = ㄨㄣˋㄊㄧ 問題，用户 11-18）。
            // 不在这里当选候选、翻页或标点：交给按键队列按当时的编码判断，收不下的照原来的路走（ImeKeyRouter.routeZhuyinHardwareKey）。
            if (zhuyinHardwareKey(keyCode, e)) {
                keyCodeToKey(keyCode, false)?.let { key ->
                    keyRouter.handleKeyPress(key, false, hardwareEvent = KeyEvent(e))
                    return true
                }
            }
            // Resolve cursor/candidate actions after earlier letters in the same FIFO.
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ||
                keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
                keyCode == KeyEvent.KEYCODE_SPACE || keyCode == KeyEvent.KEYCODE_ESCAPE ||
                keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER ||
                hardwareCandidateDigitIndex(keyCode, e.isShiftPressed) != null) {
                if (keyRouter.handleHardwareCandidateKey(keyCode, e)) {
                    hardwareCandidateNavigationKeys += keyCode
                    return true
                }
                return super.onKeyDown(keyCode, event)
            }
        }
        // 按用户的翻页设置认翻页键（#549）：以前这里按默认全开算，关了「逗号和句号翻页」的 < > , . 也进这条路，
        // 再被下面直接按全角上屏（＜），不像翻页开着时那样交给方案的标点表（< 出《〈«）。关了的键走普通符号那条路。
        val pagingKey = hardwareCandidatePageDirection(keyCode, hasInput = true,
            modified = e.isCtrlPressed || e.isAltPressed || e.isMetaPressed, options = uiState.value.hardwareOptions) != 0
        if (hasHardwareKeyboard && pagingKey) {
            val symbol = keyCodeToKey(keyCode, e.isShiftPressed)
            if (symbol != null) {
                val pageDirection = hardwareCandidatePageDirection(keyCode, hasInput = true,
                    modified = false, options = uiState.value.hardwareOptions)
                if (pageDirection == 0) {
                    // Rime also binds -= and [] to paging. An explicitly disabled group
                    // must use the ordinary symbol-key path, not reach that second binding.
                    if (inputReadiness.ticket() != null && !keyRouter.hasPendingCandidateCommit) {
                        textCommit.commitLiteralText(symbol, hardware = true)
                    }
                } else {
                    // Check composition inside the FIFO queue, after preceding letters/commits.
                    // UI candidates may still be empty during rapid physical input.
                    keyRouter.handleKeyPress(symbol, e.isShiftPressed, hardwarePageDirection = pageDirection)
                }
                return true
            }
        }
        val chinese = uiState.value.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE
        // Caps Lock while composing commits the letters as typed (as on the desktop); the system
        // still toggles the lock, so the key is not consumed.
        if (keyCode == KeyEvent.KEYCODE_CAPS_LOCK && hasHardwareKeyboard && e.repeatCount == 0 &&
            chinese && !uiState.value.isAsciiMode) keyRouter.commitCompositionAsTyped()
        // Caps Lock inverts letter case like Shift (digits and symbols keep their own Shift meaning);
        // a capital letter in Chinese is typed literally.
        val capsLetter = e.isCapsLockOn && keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z
        val isShifted = e.isShiftPressed != capsLetter
        val key = keyCodeToKey(keyCode, isShifted)
        if (key != null) {
            keyRouter.handleKeyPress(key, isShifted, hardwareEvent = if (hasHardwareKeyboard) KeyEvent(e) else null)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private var lastQuickSendBackDismissUptimeMs: Long = 0L

    internal fun dismissQuickSendFormToClipboard() {
        val current = uiState.value
        if (!current.showQuickSendForm) return
        val returnToFavorites = current.quickSendReturnToFavorites
        val wasEnglishWord = current.quickSendEditingEnglishWord != null
        closeQuickSend()
        if (!wasEnglishWord) {
            keyboardViewModel.showOverlay(OverlayRoute.Clipboard(0, favorites = returnToFavorites))
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        syncPhysicalShift(keyCode, event, down = false)
        if (settingsPreviewEditor) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                // 设置页里调节键盘时按返回 = 取消：切过的悬浮、分体、尺寸都不留下，只有「确认」才算数。
                if (event?.isCanceled != true) {
                    if (uiState.value.showKeyboardResize) cancelKeyboardResize()
                    requestHideSelf(0)
                }
                return true
            }
            return if (event?.isSystem == true) super.onKeyUp(keyCode, event) else true
        }
        if (hardwareGamePassthrough) return super.onKeyUp(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_ALT_RIGHT && (rightAltPressed || rightAltVoiceStarted)) {
            val shouldFinishVoice = rightAltVoiceStarted
            cancelRightAltVoiceHold(stopActiveVoice = false)
            if (shouldFinishVoice) {
                if (uiState.value.isVoiceMode) {
                    endVoiceSession()
                    microphoneRestoreCompact = false
                }
                return true
            }
        }
        event?.let { hardwareCapsLockState.value = it.isCapsLockOn }
        if (uiState.value.inputTarget is InputTarget.QuickSend && keyCode in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) return true
        if (uiState.value.showQuickSendForm && keyCode in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE)) {
            if (event?.isCanceled != true) {
                lastQuickSendBackDismissUptimeMs = SystemClock.uptimeMillis()
                dismissQuickSendFormToClipboard()
            }
            return true
        }
        if (glossShiftKeys.remove(keyCode)) return true
        if (ctrlEnterKeys.remove(keyCode)) return true
        val clipboardConsumed = clipboardNavigationKeys.remove(keyCode)
        val candidateConsumed = hardwareCandidateNavigationKeys.remove(keyCode)
        if (candidateConsumed) keyRouter.releaseHardwareCandidateKey(keyCode)
        if (hasHardwareKeyboard && event != null) {
            val shortcut = hardwareLanguageShortcuts.up(keyCode, event.eventTime, event.isCanceled, uiState.value.hardwareOptions)
            shortcut.switchMode?.let { switchHardwareLanguage(it) }
            if (shortcut.consume || clipboardConsumed || candidateConsumed) return true
            if ((keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) &&
                !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed) return true
        }
        if (clipboardConsumed || candidateConsumed) return true
        // Back leaves clipboard search the way its X does: back to the clipboard, keyboard kept.
        if (keyCode == KeyEvent.KEYCODE_BACK && uiState.value.clipboardSearchVisible) {
            if (event?.isCanceled != true) closeClipboardSearch(openBoard = true)
            return true
        }
        val overlay = keyboardViewModel.page.value as? KeyboardPage.Overlay
        if (keyCode == KeyEvent.KEYCODE_BACK && overlay != null) {
            // 部分系统在弹出窗口与输入法窗口间会对同一次返回手势连发两次 KEYCODE_BACK（间隔 ~1ms），
            // 刚从新增/编辑弹窗退回剪贴板时吃掉紧随其后的重复返回键，避免瞬间又退回键盘。
            if (SystemClock.uptimeMillis() - lastQuickSendBackDismissUptimeMs < 150L) return true
            if (event?.isCanceled != true) {
                keyboardViewModel.backFromOverlay()
            }
            return true
        }
        // 候选展开着时返回只收起展开页，编码和键盘都留着（11-03：一下就把展开、键盘和编码全清了）。
        if (keyCode == KeyEvent.KEYCODE_BACK && keyboardViewModel.candidatePageExpanded.value) {
            if (event?.isCanceled != true) keyboardViewModel.setCandidatePageExpanded(false)
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && uiState.value.handwritingExpanded) {
            if (event?.isCanceled != true) {
                com.kingzcheung.xime.ui.keyboard.HandwritingFullscreenMemory.write(this, false)
                uiState.value = uiState.value.copy(handwritingExpanded = false, handwritingRestored = false)
            }
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && compositionEditHost.hasActiveEditor) {
            if (event?.isCanceled != true) compositionEditHost.exit()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && uiState.value.showKeyboardResize) {
            if (event?.isCanceled != true) cancelKeyboardResize()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && hasHardwareKeyboard && hardwareKeyboardDisplay.screenKeyboardRequested) {
            if (event?.isCanceled != true) collapseScreenKeyboardToHardwareToolbar()
            return true
        }
        // 返回键就是退出键盘：未开连续语音时结束听写；开了连续语音则先记下续听再停麦，回来自动续听。
        if (keyCode == KeyEvent.KEYCODE_BACK && event?.isCanceled != true && uiState.value.isVoiceMode &&
            !voiceKeepsListeningAfter(VoiceSessionEnd.BACK_KEY)) {
            if (voicePillResumeEnabled()) {
                noteVoicePillInterrupted(VoiceSessionEnd.BACK_KEY)
                voiceStopRequested = true
                voiceRecognitionHandler.endInputSession()
                restoreAfterVoiceFinish()
            } else {
                stopVoicePillResume()
                stopVoiceBeforeLeaving()
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun sendKeyEvent(keyCode: Int) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            schemaController.moveEditorCursorVertical(if (keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
            return
        }
        val connection = editorConnection() ?: return
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    override fun executeCommand(name: String) {
        when (name) {
            "clear_composition" -> {
                keyRouter.postRimeJob {
                    keyRouter.endQueuedComposition()
                    withContext(Dispatchers.Main) {
                        mainHandler.post { updateUI() }
                    }
                }
            }
            "show_ime_picker" -> {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                @Suppress("DEPRECATION")
                imm.showInputMethodPicker()
            }
            com.kingzcheung.xime.keyboard.CtrlShortcuts.ENTER_COMMAND -> ctrlEnter()
            com.kingzcheung.xime.keyboard.CtrlShortcuts.BACKSPACE_COMMAND -> ctrlBackspace()
            com.kingzcheung.xime.keyboard.CtrlShortcuts.SHIFT_ENTER_COMMAND -> shiftEnter()
            else -> com.kingzcheung.xime.keyboard.CtrlShortcuts.letterOf(name)?.let { letter ->
                // Ctrl+A/C/X/V 和编辑面板的全选、复制、剪切、粘贴同一路；终端里 Ctrl+C 等是终端自己的键，照旧发按键。
                val editing = com.kingzcheung.xime.keyboard.CtrlShortcuts.editingAction(letter)
                if (editing != null && !isTerminalEditor()) {
                    schemaController.handleToolbarEditingAction(editing)
                    return@let
                }
                // 屏幕上的符号键按住当 Ctrl：和实体键盘一样把 Ctrl+字母交给应用，编码中的拼音不动。
                val now = SystemClock.uptimeMillis()
                // 焦点在键盘自己的输入框时 Ctrl+Z 等给那个框，不给后面的应用。
                val connection = editorConnection()
                com.kingzcheung.xime.keyboard.CtrlShortcuts.keyEvents(letter, now).forEach { connection?.sendKeyEvent(it) }
            } ?: FileLogger.w(TAG, "Unknown command: $name")
        }
    }

    /**
     * Ctrl+回车 = 发送（屏幕上按住 !@# 点回车、实体键盘 Ctrl+回车）。还在打字、或在键盘自己的输入框里（快捷发送、
     * 工具面板）时和回车一样，只上屏编码，不把拼音发出去；终端照实体键盘发 Ctrl+回车；其他按 [EnterKeyAction.ctrlEnter]，
     * 和 Ctrl+A/C/X/V 同一条编辑队列。
     */
    private fun ctrlEnter() {
        val composing = candidateState.value.let { it.isComposing || it.inputText.isNotEmpty() || it.preeditText.isNotEmpty() } ||
            t9PartialSegments.isNotEmpty()
        val state = uiState.value
        when {
            composing || state.inputTarget.isInternal ->
                keyRouter.handleKeyPress("enter", false)
            isTerminalEditor() -> currentInputConnection?.let { ic ->
                com.kingzcheung.xime.keyboard.CtrlShortcuts.enterKeyEvents(SystemClock.uptimeMillis()).forEach(ic::sendKeyEvent)
            }
            else -> schemaController.handleToolbarEditingAction("send")
        }
    }

    /**
     * Ctrl+删除（屏幕上按住 !@# 点删除，用户 11-13）：还在打字时和删除一样删编码；否则和实体键盘一样把 Ctrl+删除交给应用
     * （系统输入框删到上一个词的开头）。焦点在键盘自己的输入框时给那个框。
     */
    private fun ctrlBackspace() {
        val composing = candidateState.value.let { it.isComposing || it.inputText.isNotEmpty() || it.preeditText.isNotEmpty() } ||
            t9PartialSegments.isNotEmpty()
        if (composing) {
            keyRouter.handleKeyPress("delete", false)
            return
        }
        val connection = editorConnection()
        com.kingzcheung.xime.keyboard.CtrlShortcuts.backspaceKeyEvents(SystemClock.uptimeMillis()).forEach { connection?.sendKeyEvent(it) }
    }

    /**
     * Shift+回车 = 换行（屏幕上按住 Shift 点回车、从 Shift 拖到回车、实体键盘 Shift+回车），不管应用把回车设成什么
     * （用户 11-04）。还在打字、或在键盘自己的输入框里时和回车一样只上屏编码；终端发 Shift+回车键；
     * 其他按 [EnterKeyAction.shiftEnter]，和 Ctrl+回车同一条编辑队列。
     */
    private fun shiftEnter() {
        when {
            enterStaysPlain() -> keyRouter.handleKeyPress("enter", false)
            isTerminalEditor() -> currentInputConnection?.let { ic ->
                com.kingzcheung.xime.keyboard.CtrlShortcuts.shiftEnterKeyEvents(SystemClock.uptimeMillis()).forEach(ic::sendKeyEvent)
            }
            else -> schemaController.handleToolbarEditingAction("newline")
        }
    }

    /** 还在打字、或焦点在键盘自己的输入框（快捷发送、工具面板）：Shift+回车和回车一样。 */
    private fun enterStaysPlain(): Boolean {
        val composing = candidateState.value.let { it.isComposing || it.inputText.isNotEmpty() || it.preeditText.isNotEmpty() } ||
            t9PartialSegments.isNotEmpty()
        val state = uiState.value
        return composing || state.inputTarget.isInternal
    }

    override fun repeatLastInput() {
        val lastText = predictionManager.lastCommittedText
        if (lastText.isNotEmpty()) {
            currentInputConnection?.commitText(lastText, 1)
        }
    }

    override fun dispatchKey(key: String) {
        // 与物理键盘 onKeyDown 同一入口：handleKeyPress 内部自行调度到 key-processing 线程
        keyRouter.handleKeyPress(key, false)
    }

    internal fun switchToSystemInputMethod(imeId: String) {
        if (imeId.isBlank()) return
        val switched = runCatching {
            @Suppress("DEPRECATION")
            switchInputMethod(imeId)
            true
        }.getOrDefault(false)
        if (!switched) {
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as? android.view.inputmethod.InputMethodManager
            @Suppress("DEPRECATION")
            imm?.showInputMethodPicker()
        }
    }

    internal fun openSystemInputMethodSettings() {
        val launched = runCatching {
            val intent = android.content.Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            android.widget.Toast.makeText(this, "无法打开系统输入法设置", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // ── 原有方法 ──

    
    /** 上一次开始输入时这个框要不要数字面板；只用来认出同一界面里数字框和文字框之间的切换（#333）。 */
    private var lastStartWantedNumberPanel: Boolean? = null

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        PairedSymbols.invalidatePendingCaretCheck()
        clearSmartPunctuationState()
        endGlidePreview()
        super.onStartInput(attribute, restarting)
        inlineSuggestionManager?.onStartInput(attribute?.packageName)
        editorStartedAt = android.os.SystemClock.uptimeMillis()
        val preview = KeyboardPanelLaunch.isPreview(attribute, packageName)
        val requestedTool = if (preview) KeyboardPanelLaunch.editorPanel(attribute) else null
        if ((preview || settingsPreviewEditor) && requestedTool != KeyboardPanelLaunch.Panel.RESIZE) cancelKeyboardResize()
        settingsPreviewEditor = preview
        settingsPreviewPanel = requestedTool
        settingsExample = KeyboardPanelLaunch.Example.entries.firstOrNull { preview && it.option == attribute?.privateImeOptions }
            ?: KeyboardPanelLaunch.Example.Keyboard
        KeyboardPanelLaunch.previewVisible = settingsPreviewEditor && isInputViewShown
        if (!restarting) {
            settingsResizeBounds = null
        }
        // 宿主在打拼音时重启了同一个输入框（QQ 留言板等每改一次字就重设文字）：编码原样还在就接着打。
        val resumingAfterLock = lockCompositionSuspended
        if (resumeCompositionAfterRestart(attribute, restarting, resumingAfterLock)) {
            lockCompositionSuspended = false
            if (resumingAfterLock) {
                setInputLifecycleResumed(true)
                refreshLockResumedCandidates()
            }
            return
        }
        lockCompositionSuspended = false
        // 新连接开始时旧组合区一律失效；同一输入框重启时撤掉被定格的拼音编码。
        val identity = attribute?.let { Triple(it.packageName, it.fieldId, it.inputType) }
        val sameField = restarting && identity != null && identity == lastEditorIdentity
        // 听写中宿主重启了同一个输入框（B 站评论框写满一行时重设文字、改输入类型，光标被放回开头）：
        // 不算换输入框，听写接着写（见 VoiceRecognitionHandler.continueAfterHostRestart）。
        val voiceThroughRestart = restarting && (uiState.value.isVoiceMode || voiceRecordingStarted) &&
            !attribute?.packageName.isNullOrEmpty() && attribute?.packageName == lastEditorIdentity?.first &&
            attribute?.fieldId == lastEditorIdentity?.second &&
            !EditorInfoClassifier.isSecretEditor(attribute) &&
            !com.kingzcheung.xime.settings.IncognitoState.isSensitiveEditor(attribute)
        val hostCaretsBeforeRestart = listOf(voiceHostCaret, voiceHostCaretBefore)
        lastEditorIdentity = identity
        // Search belongs to the field it was opened in; another field starts without it.
        if (!sameField) closeClipboardSearch(openBoard = false)
        // 换了输入框：上一处刚上屏的词不再跟着退格减学习。
        if (!sameField) rimeEngine.rejectedCommit.clear()
        val detachedComposition = inlineComposition.detach()
        detachedComposition?.let { removeDetachedComposition(it, attribute, restarting, sameField) }
        // 新输入框的初始光标：之后打的拼音从这里开始写（重启后靠它找回编码）。
        if (detachedComposition == null) inlineComposition.selectionReported(attribute?.initialSelStart ?: -1, attribute?.initialSelEnd ?: -1, -1, -1)
        englishEditorReadCapability.clear()
        if (inputStallWatchdog == null) inputStallWatchdog = InputStallWatchdog(
            scope = serviceScope,
            main = mainHandler,
            isInteractive = { (getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive },
            worker = { keyProcessingThread },
        )
        // 卡顿记录只在键盘显示时跑：输入框有焦点但键盘收着（聊天页翻消息）时不再每 0.25 秒唤醒两条线程。
        if (imeWindowShown) inputStallWatchdog?.start()
        hardwareLanguageShortcuts.reset()
        cancelRightAltVoiceHold(stopActiveVoice = false)
        clipboardKeyboard.reset()
        clipboardNavigationKeys.clear()
        hardwareCandidateNavigationKeys.clear()
        glossShiftKeys.clear()
        com.kingzcheung.xime.gloss.CandidateGlossary.physicalShiftHeld.value = false
        com.kingzcheung.xime.gloss.CandidateGlossary.t9NextHeld.value = false
        clipboardRestoreCompact = false
        microphoneRestoreCompact = false
        symbolRestoreCompact = false
        uiState.value = uiState.value.copy(hardwareOptions = com.kingzcheung.xime.settings.HardwareKeyboardPreferences.read(this))
        // A hardware keyboard can switch editors without starting the soft input view.
        // Never keep the previous editor's position while waiting for this connection.
        uiState.value = uiState.value.copy(cursorAnchor = null, editorBounds = null)
        // 切换输入框时自动恢复实体键盘悬浮浮条形态，避免上一次展开全键盘残留到下一次点输入框。
        if (!sameField && hasHardwareKeyboard && hardwareKeyboardDisplay.screenKeyboardRequested) {
            hardwareKeyboardDisplay = hardwareKeyboardDisplay.collapseToToolbar()
        }
        // 物理键盘切输入框或重新点按输入框时唤醒变淡的工具条；真正切换输入框时同步关闭旧剪贴板浮窗。
        if (!sameField) hardwareToolbarShowToken.value++ else hardwareToolbarWakeToken.value++
        updateHardwareKeyboardConnection()
        applyCompactMode()
        requestHardwareCursorUpdates()
        if (!voiceThroughRestart) noteVoicePillInterrupted(VoiceSessionEnd.FOCUS_TO_OTHER_FIELD)
        newInputGeneration(keepVoice = voiceThroughRestart)
        if (!voiceThroughRestart && (uiState.value.isVoiceMode || voiceRecordingStarted)) {
            voiceRecognitionHandler.abandonSession()
            voiceRecognitionHandler.cancelPreStart()
            restoreAfterVoiceFinish()
        }
        schemaController.resetEditorSelection()
        schemaController.observeEditorSelection(attribute?.initialSelStart ?: -1, attribute?.initialSelEnd ?: -1)
        setInputLifecycleResumed(true)
        loadDarkModePreference()

        val editorPresentation = beginEditorField(attribute, restarting)
        // 新输入框从框架给的初始光标开始记；刚撤掉过定格的编码时光标已变，等宿主报来。密码框、终端不记。
        (currentInputConnection as? TrackedInputConnection)?.memory?.started(
            if (detachedComposition == null) attribute?.initialSelStart ?: -1 else -1,
            if (detachedComposition == null) attribute?.initialSelEnd ?: -1 else -1,
            enabled = !editorSecret && !TerminalEditor.active)
        voicePillResumePending = voicePillResumeEnabled() && voicePillResume.appliesTo(attribute?.packageName) &&
            voicePillResumeFieldAllowedOrAudioSettling()
        // 同一应用内切窗口/切输入框且键盘保持显示（不一定会再回调 onStartInputView/onWindowShown）时，
        // 直接排上续听，避免 voicePillResumePending 悬空导致连续语音断掉。
        if (voicePillResumePending && isInputViewShown && !settingsPreviewEditor &&
            !uiState.value.isCompact && !uiState.value.isVoiceMode) {
            voicePillResumePending = false
            scheduleVoicePillResume()
        }
        if (!sameField) {
            lastClearedText = ""
            lastClearedTextAnchor = null
            if (lastClearedComposition != null) inputCommands.submit { rimeEngine.discardClearUndo() }
            lastClearedComposition = null
            lastClearedDocument = null
        }
        lastSwipeDelete = null

        // 旧组合区已在 onStartInput 开头脱离（重启输入时框架也会定格它），此处不再保留标记，
        // 避免 endComposingInputBox 对新连接执行 setComposingText("")（选中文字时等于删除选区）。

        predictionManager.clearCommittedText()
        // 换了输入框（QQ 收起键盘后再点回草稿）：上一个输入框里还没回来的联想、按下退格时留的「在等联想」一并作废。
        // 不作废的话，回来后的第一下退格会被当成「取消联想」吞掉，看起来就是要按两下（用户 11-02）。同一输入框重启不动。
        if (!sameField) predictionManager.invalidatePendingPredictions()
        // 新输入会话清空 partial commit 累积：外部 UI（如设置页输入框"清除"按钮仅清 Compose
        // state）会触发 restartInput → 此处重建 T9，若残留累积会被 buildT9DisplayState 拼进
        // preedit 回灌输入框（2026-08-07 日志实证：清除后 testText 从 '' 回灌为 '几乎'）。
        t9PartialSegments.clear()
        debugLog("onStartInput: cleared lastCommittedText restarting=$restarting sameField=$sameField page=${keyboardViewModel.page.value::class.simpleName}")

        // 跨进程同步文件日志开关（开关在主进程设置页切换）
        FileLogger.setVerboseLoggingEnabled(
            SettingsPreferences.isVerboseLoggingEnabled(this)
        )
        
        // 从地址栏这类单独记语言的框出来，方案回到进框前的，名字要等准备时重读（#353：空格显示意大利语，打的是中文）。
        if (editorPresentation.currentSchemaId != uiState.value.currentSchemaId) schemaNameStale = true
        SentenceEditPairLearning.discardSession(uiState.value.inputSessionId)
        val nextSessionId = System.nanoTime()
        uiState.value = uiState.value.copy(
            inputSessionId = nextSessionId,
            // 语言键菜单里中文指向进框前的方案：网址、邮箱框和可见密码框（代码编辑器）都先给英文、能切回中文。
            isAddressField = editorInputPolicy.field.allowsNativeInput,
            isAsciiMode = editorPresentation.isAsciiMode,
            currentSchemaId = editorPresentation.currentSchemaId,
            clipboardImagesExpanded = false,
            isSttEnabled = SettingsPreferences.isSttEnabled(this@XimeInputMethodService),
        )
        syncInputTargetGeneration()
        // 同一输入框被宿主 restartInput（如清空后 Compose TextField/聊天框重连）：
        // 刷新撤回编码绑定的会话与连接，仍由 undo_clear 的光标前后文本与 revision 校验兜底安全。
        if (sameField) {
            val savedComp = lastClearedComposition
            if (savedComp != null) {
                val liveIc = editorConnection()
                if (liveIc != null && !editorSecret) {
                    lastClearedComposition = savedComp.copy(session = nextSessionId, connection = liveIc)
                } else {
                    inputCommands.submit { rimeEngine.discardClearUndo() }
                    lastClearedComposition = null
                }
            }
            val savedText = lastClearedTextAnchor
            if (savedText != null) {
                val liveIc = editorConnection()
                if (liveIc != null && !editorSecret) {
                    lastClearedTextAnchor = savedText.copy(session = nextSessionId, connection = liveIc)
                } else {
                    lastClearedText = ""
                    lastClearedTextAnchor = null
                }
            }
        }
        // 听写接上新的输入会话；文字或光标对不上时照旧结束听写。说进翻译栏这类键盘自己的框时，宿主重启后结束听写，
        // 不拿宿主的光标去对键盘里的框。
        if (voiceThroughRestart && (voiceTarget.internal || !voiceRecognitionHandler.continueAfterHostRestart(hostCaretsBeforeRestart))) {
            noteVoicePillInterrupted(VoiceSessionEnd.FOCUS_TO_OTHER_FIELD)
            val canResumeHere = voicePillResume.armed &&
                voicePillResumeEnabled() &&
                voicePillResume.appliesTo(attribute?.packageName) &&
                voicePillResumeFieldAllowedOrAudioSettling()
            voicePillRestartInPlace = canResumeHere && isInputViewShown && !settingsPreviewEditor && !uiState.value.isCompact
            if (!voicePillRestartInPlace && canResumeHere) {
                voicePillResumePending = true
            }
            voiceRecognitionHandler.endInputSession()
            if (uiState.value.isVoiceMode || voiceRecordingStarted) restoreAfterVoiceFinish()
        }
        voiceHostCaretBefore = -1
        voiceHostCaret = attribute?.takeIf { it.initialSelStart >= 0 && it.initialSelStart == it.initialSelEnd }?.initialSelStart ?: -1

        // Show the existing layout immediately. Native preparation is queued below,
        // before the first key, rather than loading translators on this callback.
        // 同一个界面里换输入框时宿主只给 restarting：数字框和文字框之间换了才照新框复位键盘（#333）；
        // 同一类框照旧不动，QQ 这类每打一个字都重启输入的宿主不会把手动切的键盘打回去。
        val wantsNumberPanel = editorInputPolicy.field.numberPanel ||
            (EditorInfoClassifier.isNumberEditor(attribute) && SettingsPreferences.isAutoNumberKeyboardEnabled(this))
        val keyboardRestart = restarting && (lastStartWantedNumberPanel ?: wantsNumberPanel) == wantsNumberPanel
        lastStartWantedNumberPanel = wantsNumberPanel
        if (!keyboardRestart) keyboardViewModel.resetKeyboard(uiState.value.isAsciiMode,
            uiState.value.currentSchemaId.ifBlank { SettingsPreferences.getCurrentSchema(this) },
            wantsNumberPanel)
        synchronizeKeyboardInputSession()

        // 先算出新会话的候选状态（含有效剪贴板预览）再一次性写入，避免重启输入时先闪一帧空工具栏。
        sessionController.resetGlideTracking()
        ensureClipboardManagerInitialized()
        var nextCandidateState = CandidateState()
        try {
            if (clipboardManager.images.pasteFailure.value?.packageName != attribute?.packageName) clipboardManager.images.clearPasteFailure()
            clipboardManager.refreshClipboard()
            // 「候选栏显示刚复制的内容」关掉时只剩验证码，图片也不冒出来。
            val showCopied = com.kingzcheung.xime.clipboard.clipboardShowsInCandidateBar(this)
            val recentItems = clipboardManager.getRecentItems(30, includeCopied = showCopied)
            recentClipboardItemsState.value = recentItems
            val recentImage = clipboardManager.images.preview.value?.takeIf { showCopied && it.timestamp >= (recentItems.maxOfOrNull { item -> item.timestamp } ?: 0) }
            // 将最近剪切板内容显示在候选栏。没有可显示的就不标成「在显示剪贴板」：以前一律标上，
            // 回到输入框（微信退出聊天再进来）第一下退格只去收起这个看不见的剪贴板，不删字（用户 11-01）。
            val presentation = clipboardBarPresentation(recentItems)
            val smsText = clipboardManager.verificationCode.value?.text
            nextCandidateState = CandidateState(
                candidates = presentation.shownTexts,
                clipboardExtractedCount = presentation.extractedCount,
                clipboardDualItems = presentation.isDualItems,
                clipboardImage = recentImage,
                smsVerificationCode = smsText,
                candidateComments = emptyList(),
                isShowingRecentClipboard = presentation.choices.isNotEmpty() || recentImage != null
            )
            clipboardBarSeen = Triple(recentItems, recentImage, smsText)
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to get recent clipboard items", e)
        }
        candidateState.value = nextCandidateState

        // 监听clipboardItems变化，更新候选栏
        clipboardCollectorJob?.cancel()
        clipboardCollectorJob = serviceScope.launch {
            combine(clipboardManager.clipboardItems, clipboardManager.verificationCode, clipboardManager.images.preview) { _, _, _ -> Unit }.collect {
                val showCopied = com.kingzcheung.xime.clipboard.clipboardShowsInCandidateBar(this@XimeInputMethodService)
                val items = clipboardManager.getRecentItems(30, includeCopied = showCopied)
                if (!canShowClipboardSuggestions(candidateState.value.isComposing,
                        candidateState.value.pendingEnglishText, inputCommands.hasPendingCommands)) return@collect
                val image = clipboardManager.images.preview.value?.takeIf { showCopied && it.timestamp >= (items.maxOfOrNull { item -> item.timestamp } ?: 0) }
                val seen = Triple(items, image, clipboardManager.verificationCode.value?.text)
                if (seen == clipboardBarSeen && (items.isNotEmpty() || image != null) == candidateState.value.isShowingRecentClipboard) return@collect
                clipboardBarSeen = seen
                recentClipboardItemsState.value = items
                if (items.isNotEmpty() || image != null) {
                    // 清空Rime联想词等
                    rimeEngine.clearComposition()
                    val presentation = clipboardBarPresentation(items)
                    candidateState.value = candidateState.value.copy(
                        candidates = presentation.shownTexts,
                        clipboardExtractedCount = presentation.extractedCount,
                        clipboardDualItems = presentation.isDualItems,
                        clipboardImage = image,
                        smsVerificationCode = clipboardManager.verificationCode.value?.text,
                        candidateComments = emptyList(),
                        inputText = "",
                        isComposing = false,
                        associationCandidates = emptyList(),
                        favoriteMatches = emptyList(),
                        isShowingRecentClipboard = presentation.choices.isNotEmpty() || image != null
                    )
                } else if (candidateState.value.isShowingRecentClipboard) {
                    // 如果没有recent items，清空候选栏
                    candidateState.value = candidateState.value.copy(
                        candidates = emptyList(),
                        clipboardImage = null,
                        clipboardExtractedCount = 0,
                        clipboardDualItems = false,
                        candidateComments = emptyList(),
                        isShowingRecentClipboard = false,
                        candidateActions = emptyList()
                    )
                }
            }
        }

        // 引擎准备（换方案、读方案列表、恢复开关）等键盘真弹出来再做：键盘收着时换应用不再白跑一遍。
        // 接着实体键盘时不弹软键盘也要打字，照旧马上做。
        val preparation = PendingEditorPreparation(keyboardRestart, EditorInfoClassifier.isNumberEditor(attribute))
        if (hasHardwareKeyboard) {
            pendingEditorPreparation = null
            EditorInputPreparation(this).schedule(preparation.restarting, preparation.numberEditor)
        } else {
            pendingEditorPreparation = preparation
        }
        attribute?.let { updateEnterKeyText(it) }
    }
    
    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        com.kingzcheung.xime.settings.CellWordAutoUpdate.onKeyboardShown()
        hardwareToolbarShowToken.value++
        // 进框时留下的引擎准备在这里做，排在下面「退出英文」前面（同一个引擎队列，先后执行）。
        pendingEditorPreparation?.let {
            pendingEditorPreparation = null
            EditorInputPreparation(this).schedule(it.restarting, it.numberEditor)
        }
        // #404「打开键盘时退出英文」：每次弹出都查（收起再打开、回到应用时系统不一定再调 onStartInput）。
        EditorInputPreparation(this).leaveEnglishOnShow(restarting)
        ensureInputAreaFits()
        // 收起后很快又弹出（游戏里一句一句发）：手写模型不卸载；已经卸载了而手写板开着，就趁弹出先在后台加载，
        // 不等第一个字写完才加载。没开手写不加载。
        mainHandler.removeCallbacks(releaseHandwritingWhileHidden)
        if (keyboardViewModel.hasTemporaryHandwriting || keyboardViewModel.page.value ==
                com.kingzcheung.xime.keyboard.KeyboardPage.Main(com.kingzcheung.xime.keyboard.MainType.HANDWRITING)) {
            val app = applicationContext
            serviceScope.launch(Dispatchers.IO) { com.kingzcheung.xime.handwriting.HandwritingEngine.warmUp(app) }
        }
        // 要弹出了：先同步校验剪贴板预览再恢复界面，避免关屏/收起再开屏时先闪一帧工具栏图标。
        syncRecentClipboardPreview()
        wakeHiddenKeyboard()
        if (!imeWindowShown) mainHandler.postDelayed(quietHiddenKeyboard, HIDDEN_QUIET_DELAY_MS)
        KeyboardPanelLaunch.previewVisible = settingsPreviewEditor
        // 动态背景开着才查应用类别（每个包名只查一次，见 HardwareGamePackages）。
        backgroundMotionGame.value = com.kingzcheung.xime.settings.BackgroundMotionPreferences.read(this).enabled &&
            hardwareGamePackages.isGame(info?.packageName)
        KeyLatencyProbe.refresh(window.window)
        startRuntimeObservation()
        DictionaryPrefetch.onShow(this, serviceScope, rimeEngine)
        info?.let { updateEnterKeyText(it) }
        updateHardwareKeyboardConnection()
        applyCompactMode()
        softEditorBoundsOnScreen = null
        requestSoftEditorBounds()
        // 连续语音：回到刚才的应用，保持正常展开键盘并自动重新开麦。
        if (voicePillResumePending && !settingsPreviewEditor) {
            voicePillResumePending = false
            if (!uiState.value.isCompact) {
                scheduleVoicePillResume()
            }
        }
        restoreHandwritingFullscreen()
        applyWindowBackground()
        requestHardwareCursorUpdates()
        openPendingKeyboardPanel()
        // 释义词典与辅助码注释表随设置后台加载/释放；选拼音时不占内存。
        com.kingzcheung.xime.gloss.CandidateGlossary.prepare(this)
        com.kingzcheung.xime.rime.AuxCodeComments.prepare(this)
        // 通讯录插件：启用且授权时后台读入（只在内存），关了就丢掉。
        com.kingzcheung.xime.contacts.ContactSuggestions.sync(this)
        keyRouter.syncEnglishAutoShift()
        // 键盘侧轻量检查版本更新（24 小时冷却 + 尊重自动检查开关）并刷新工具栏 CJ / 设置红标状态。
        if (!settingsPreviewEditor) {
            com.kingzcheung.xime.update.AppUpdater.checkIfDue(this)
            refreshToolbarSettingsAlert()
        }
    }

    private val toolbarSettingsAlert = mutableStateOf(false)
    private var toolbarAlertJob: Job? = null

    private fun refreshToolbarSettingsAlert() {
        if (settingsPreviewEditor) {
            toolbarSettingsAlert.value = false
            return
        }
        val app = applicationContext
        toolbarAlertJob?.cancel()
        toolbarAlertJob = serviceScope.launch(Dispatchers.IO) {
            val debugForce = com.kingzcheung.xime.ui.settings.SponsorSupportPreferences.isDebugForceToolbarAlert(app)
            val hasUpdate = debugForce || com.kingzcheung.xime.update.AppUpdater.hasUnreadUpdateBadge(app)
            val hasMonthly = !hasUpdate && com.kingzcheung.xime.stats.TypingStats.isEnabled(app) &&
                com.kingzcheung.xime.stats.TypingMonthlyReportCalculator.autoPopupCandidate(
                    stats = com.kingzcheung.xime.stats.TypingStats.snapshot(app),
                    todayEpochDay = com.kingzcheung.xime.stats.TypingStats.today(),
                    lastAutoShownYearMonthCode = com.kingzcheung.xime.ui.settings.SponsorSupportPreferences.lastAutoShownMonthlyReportYm(app),
                ) != null
            val next = hasUpdate || hasMonthly
            withContext(Dispatchers.Main) {
                toolbarSettingsAlert.value = next
            }
        }
    }

    /** 手写上次是全屏就直接全屏打开（11-05）；首次和上次半屏都照旧半屏。 */
    internal fun restoreHandwritingFullscreen() {
        val state = uiState.value
        val handwritingPage = (keyboardViewModel.page.value.underlyingPage() as? KeyboardPage.Main)?.type ==
            com.kingzcheung.xime.keyboard.MainType.HANDWRITING
        if (!com.kingzcheung.xime.ui.keyboard.HandwritingFullscreenMemory.shouldRestore(
                remembered = com.kingzcheung.xime.ui.keyboard.HandwritingFullscreenMemory.read(this),
                handwritingPage = handwritingPage,
                alreadyExpanded = state.handwritingExpanded,
                compact = state.isCompact,
                voiceCollapsed = state.voiceCollapsed,
                resizing = state.showKeyboardResize,
                settingsPreview = settingsPreviewEditor,
            )) return
        if (::keyboardContainer.isInitialized) keyboardContainer.updateMatchParentHeight()
        uiState.value = state.copy(handwritingExpanded = true, handwritingRestored = true)
    }

    private var lastCursorUpdateConnection: java.lang.ref.WeakReference<InputConnection>? = null
    private var lastCursorUpdateHardware: Boolean? = null
    private var lastCursorUpdateAcceptedMode: Int = 0

    private fun resetCursorUpdateTracking() {
        lastCursorUpdateConnection = null
        lastCursorUpdateHardware = null
        lastCursorUpdateAcceptedMode = 0
    }

    private fun requestHardwareCursorUpdates() {
        val connection = currentInputConnection ?: return
        val sameConn = lastCursorUpdateConnection?.get() === connection
        if (!hasHardwareKeyboard) {
            hardwareCursorImmediateOnly = false
            // 仅在同连接刚从实体键盘切回软键盘时发一次取消；稳定软键盘路径不再在 onStartInput / onStartInputView / onWindowShown 重复发 IPC。
            if (sameConn && lastCursorUpdateHardware == true) {
                try { connection.requestCursorUpdates(0) } catch (_: Exception) { }
            }
            lastCursorUpdateConnection = java.lang.ref.WeakReference(connection)
            lastCursorUpdateHardware = false
            lastCursorUpdateAcceptedMode = 0
            return
        }
        if (sameConn && lastCursorUpdateHardware == true && lastCursorUpdateAcceptedMode != 0) {
            if (hardwareCursorImmediateOnly) {
                try { connection.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE) } catch (_: Exception) { }
            }
            return
        }
        hardwareCursorImmediateOnly = false
        val mode = InputConnection.CURSOR_UPDATE_MONITOR or InputConnection.CURSOR_UPDATE_IMMEDIATE
        fun request(flags: Int, filtered: Boolean = false): Boolean = try {
            if (filtered && AndroidPlatform.cursorAnchorFilter) connection.requestCursorUpdates(flags,
                InputConnection.CURSOR_UPDATE_FILTER_INSERTION_MARKER or InputConnection.CURSOR_UPDATE_FILTER_CHARACTER_BOUNDS or
                    InputConnection.CURSOR_UPDATE_FILTER_EDITOR_BOUNDS)
            else connection.requestCursorUpdates(flags)
        } catch (_: Exception) { false }
        val acceptedMode = when {
            AndroidPlatform.cursorAnchorFilter && request(mode, filtered = true) -> mode
            request(mode) -> mode
            request(InputConnection.CURSOR_UPDATE_MONITOR) -> InputConnection.CURSOR_UPDATE_MONITOR
            request(InputConnection.CURSOR_UPDATE_IMMEDIATE) -> InputConnection.CURSOR_UPDATE_IMMEDIATE
            else -> 0
        }
        lastCursorUpdateConnection = java.lang.ref.WeakReference(connection)
        lastCursorUpdateHardware = true
        lastCursorUpdateAcceptedMode = acceptedMode
        hardwareCursorImmediateOnly = acceptedMode == InputConnection.CURSOR_UPDATE_IMMEDIATE
        if (acceptedMode == 0) uiState.value = uiState.value.copy(cursorAnchor = null, editorBounds = null)
        debugLog("Hardware cursor request package=${currentInputEditorInfo?.packageName} mode=$acceptedMode")
    }

    private val trackedConnectionLock = Any()
    private var trackedConnection: TrackedInputConnection? = null

    /**
     * 宿主连接包一层 [TrackedInputConnection]：光标前文字已知时不再同步等宿主（宿主忙时每次 100 多毫秒）。
     * 同一个连接始终给同一个包装，`currentInputConnection !== original` 这类比较照旧成立。
     */
    override fun getCurrentInputConnection(): InputConnection? {
        val base = super.getCurrentInputConnection() ?: return null
        if (base is TrackedInputConnection) return if (TrackedInputConnection.wantsRaw) base.base else base
        if (TrackedInputConnection.wantsRaw) return base
        synchronized(trackedConnectionLock) {
            trackedConnection?.takeIf { it.base === base }?.let { return it }
            return TrackedInputConnection(base).also { trackedConnection = it }
        }
    }

    /** 宿主报来的光标还是输入框现在的光标（Android 可能晚送一条更早的「写到末尾」）。 */
    private fun hostSelectionIsCurrent(selection: Int): Boolean = currentInputConnection?.let { connection ->
        val value = runCatching { connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) }.getOrNull()
        value != null && value.selectionStart == value.selectionEnd && value.startOffset + value.selectionStart == selection
    } == true

    /**
     * 拼音写在输入框里、正在组词时，用户把光标点到（或选中到）编码以外：宿主报的组合区还在，光标不在里面。
     * 宿主可能晚送一条更早的选区，所以再问一次输入框现在的选区，对得上才算。日语读音、键盘自己的输入框、
     * 语音、密码框不管；编码显示在候选栏时光标本来就不影响组词。
     */
    private fun caretLeftInlineComposition(selStart: Int, selEnd: Int, candidatesStart: Int, candidatesEnd: Int): Boolean {
        val state = uiState.value
        if (!inlineComposition.active || inlineComposition.text.isNullOrEmpty() || !candidateState.value.isComposing ||
            state.inputTarget.isInternal || state.isVoiceMode || isSecretEditor() || schemaController.japaneseReadingOnScreen() ||
            TerminalEditor.inputTextLocation(this) != SettingsPreferences.INPUT_TEXT_INPUT_BOX) return false
        val rangeSelectedInside = selStart >= 0 && selEnd >= 0 && selStart != selEnd &&
            candidatesStart >= 0 && candidatesEnd > candidatesStart
        if (!rangeSelectedInside && !inlineCaretOutsideSpan(selStart, selEnd, candidatesStart, candidatesEnd)) return false
        val value = currentInputConnection?.let { connection ->
            runCatching { connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) }.getOrNull()
        } ?: return false
        val liveStart = value.startOffset + value.selectionStart
        val liveEnd = value.startOffset + value.selectionEnd
        return minOf(liveStart, liveEnd) == minOf(selStart, selEnd) &&
            maxOf(liveStart, liveEnd) == maxOf(selStart, selEnd)
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // 先对上回执，下面再问光标前文字时才知道记住的那份还算不算数。
        (currentInputConnection as? TrackedInputConnection)?.memory
            ?.selectionReported(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        inlineComposition.selectionReported(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val lostSpanResult = if (candidateState.value.isComposing && !uiState.value.inputTarget.isInternal &&
            !uiState.value.isVoiceMode && !isSecretEditor())
            inlineComposition.inspectAndRestoreLostSpan(currentInputConnection, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        else InlineLostSpanResult.NotLost
        val restored = (lostSpanResult as? InlineLostSpanResult.Restored)?.region
        if (restored != null) {
            val ic = currentInputConnection
            val code = inlineComposition.text
            if (ic != null && !code.isNullOrEmpty()) {
                runCatching {
                    val styled = sessionController.styledInputBoxComposing(code)
                    ic.beginBatchEdit()
                    try {
                        if (ic.setComposingText(styled, 1) && newSelStart == newSelEnd &&
                            newSelStart in restored.start..restored.end && newSelStart != restored.end) {
                            ic.setSelection(newSelStart, newSelStart)
                        }
                    } finally { ic.endBatchEdit() }
                }
            }
        }
        schemaController.observeEditorSelection(newSelStart, newSelEnd)
        val detachedByHost = lostSpanResult == InlineLostSpanResult.Detached &&
            TerminalEditor.inputTextLocation(this) == SettingsPreferences.INPUT_TEXT_INPUT_BOX &&
            !schemaController.japaneseReadingOnScreen()
        if (detachedByHost || (restored == null && caretLeftInlineComposition(newSelStart, newSelEnd, candidatesStart, candidatesEnd)))
            keyRouter.finishCompositionAfterCaretLeft()
        // 翻译栏拿着输入时用户点了应用输入框（光标变了，不是译文写出来的）：输入回到应用。
        // 输入框被应用清空（点了发送）不算：接着在栏里打下一句。
        if (liveToolBar.userMovedHostCaret(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd) &&
            !(newSelStart == 0 && newSelEnd == 0 && hostFieldEmpty())) setLiveBarFocus(false)
        val hostCaret = if (newSelStart >= 0 && newSelStart == newSelEnd) newSelStart else -1
        if (hostCaret != voiceHostCaret) { voiceHostCaretBefore = voiceHostCaret; voiceHostCaret = hostCaret }
        // 闲置状态下用户点击输入框移动光标时，让变淡的物理键盘工具条短暂恢复不透明一次。
        if (uiState.value.isCompact && !candidateState.value.isComposing && !uiState.value.isVoiceMode &&
            (oldSelStart != newSelStart || oldSelEnd != newSelEnd)) {
            hardwareToolbarWakeToken.value++
        }
        // 智能标点回改锚点校验：用户主动框选或把光标移离标点落点后立即失效，避免回改另一处已有逗号。
        if (pendingSmartPunctuation != null) {
            if (newSelStart != newSelEnd || newSelStart < 0) {
                pendingSmartPunctuation = null
                pendingSmartPunctuationCaret = null
            } else {
                val anchor = pendingSmartPunctuationCaret
                if (anchor == null) {
                    pendingSmartPunctuationCaret = newSelStart
                } else if (newSelStart != anchor) {
                    pendingSmartPunctuation = null
                    pendingSmartPunctuationCaret = null
                }
            }
        }
        if (restored != null || oldSelStart != newSelStart || oldSelEnd != newSelEnd) {
            inlineComposition.hostCaret(restored?.start ?: candidatesStart, restored?.end ?: candidatesEnd, newSelStart, newSelEnd)?.let { offset ->
                val state = uiState.value
                if (!state.inputTarget.isInternal && !state.isAsciiMode && state.inputProfile.capabilities.editablePinyin &&
                    candidateState.value.isComposing && TerminalEditor.inputTextLocation(this) == SettingsPreferences.INPUT_TEXT_INPUT_BOX &&
                    currentInputConnection?.let { connection ->
                        // Android can deliver an earlier write-to-end after a newer caret move.
                        val value = runCatching { connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) }.getOrNull()
                        value != null && value.selectionStart == value.selectionEnd &&
                            value.startOffset + value.selectionStart == newSelStart
                    } == true &&
                    compositionEditHost.handleCursorMove("preedit_cursor:inline:$offset")) {
                    inlineComposition.moveCaret(offset)
                } else if (!state.inputTarget.isInternal && schemaController.japaneseReadingOnScreen() &&
                    TerminalEditor.inputTextLocation(this) == SettingsPreferences.INPUT_TEXT_INPUT_BOX &&
                    currentInputConnection?.let { connection ->
                        val value = runCatching { connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) }.getOrNull()
                        value != null && value.selectionStart == value.selectionEnd &&
                            value.startOffset + value.selectionStart == newSelStart
                    } == true) {
                    inlineComposition.moveCaret(offset)
                    keyRouter.postRimeJob("japanese_caret") { japaneseInputController.placeCaret(offset) }
                }
            }
        }
        if (uiState.value.isVoiceMode && uiState.value.voiceSticky && !voiceStopRequested) {
            // 听写中输入框从有字变成空：多半是点了发送，听写结束。
            // 绕过 TrackedInputConnection 缓存直读宿主，避免 carets 队首残留 0 时误返回发送前旧字。
            val ic = currentInputConnection
            val rawIc = ic?.let { (it as? TrackedInputConnection)?.base ?: it }
            val text = runCatching {
                val before = rawIc?.getTextBeforeCursor(1, 0)
                val after = rawIc?.getTextAfterCursor(1, 0)
                if (before == null || after == null) null else before.toString() + after.toString()
            }.getOrNull()
            val nowMs = android.os.SystemClock.uptimeMillis()
            val keyboardDeleted = nowMs <= voiceKeyboardDeletionUntilMs
            if (voiceFieldCleared(voiceFieldHadText, text, suppressedByKeyboardDeletion = keyboardDeleted)) {
                (ic as? TrackedInputConnection)?.memory?.edited()
                noteVoicePillInterrupted(VoiceSessionEnd.FIELD_CLEARED)
                voicePillRestartInPlace = voicePillResume.armed
                stopVoiceAfterFieldCleared()
            } else if (!text.isNullOrEmpty()) {
                voiceFieldHadText = true
                voiceKeyboardDeletionUntilMs = 0L
            } else if (keyboardDeleted) {
                voiceFieldHadText = false
            }
        }
        // 验证码已经进了输入框（手打、系统粘贴或应用自动填充）：候选栏不再提示它。
        val smsCode = if (::clipboardManager.isInitialized) clipboardManager.verificationCode.value?.text else null
        if (smsCode != null && com.kingzcheung.xime.clipboard.ClipboardManager.smsCodeEntered(smsCode,
                runCatching { currentInputConnection?.getTextBeforeCursor(smsCode.length, 0) }.getOrNull())) {
            clipboardManager.dismissVerificationCode()
        }
        val current = candidateState.value
        if (!current.isComposing && current.inputText.isEmpty() &&
            (predictionManager.hasPendingPrediction || current.associationCandidates.isNotEmpty() || current.pendingEnglishText.isNotEmpty())) {
            val queryLen = maxOf(25, current.pendingEnglishText.length)
            // 英文滑行实时预览会临时写入 composing 预览文本；此时比较预览前的真实上下文，
            // 避免把刚打完的待转大写词（如 i）或上一笔滑行词误判为“上下文已变化”而清空。
            val before = runCatching {
                glideInputPreview.textBeforePreview(queryLen)
                    ?: currentInputConnection?.getTextBeforeCursor(queryLen, 0)?.toString()
            }.getOrNull()
            // 光标前明明有字却读回空串：宿主读不了光标前文字，不当作文字变了（否则刚出的联想马上被清掉）。
            val unreadable = before != null && before.isEmpty() && newSelStart > 0
            val contextChanged = before != null && !unreadable && if (current.pendingEnglishText.isNotEmpty()) {
                if (before.endsWith(current.pendingEnglishText)) {
                    false
                } else if (inputCommands.hasPendingCommands ||
                    isStaleEnglishSelectionEcho(before, current.pendingEnglishText, oldSelStart, newSelStart, newSelEnd)) {
                    // 物理键盘快速连打（如 w -> o -> o）时，宿主可能晚一拍回执前一个字母的选区；
                    // 忽略这种落后 1~4 字符的旧回执，避免中途清空英文候选引起闪烁。
                    false
                } else {
                    true
                }
            } else if (keyRouter.matchesEnglishNextWordAnchor(before)) {
                false
            } else {
                !predictionManager.matchesCommittedContext(before, oldSelStart, newSelStart)
            }
            if (newSelStart != newSelEnd || contextChanged) {
                predictionManager.invalidatePendingPredictions()
                before?.let(predictionManager::replaceCommittedText)
                candidateState.value = current.copy(
                    associationCandidates = emptyList(),
                    pendingEnglishText = "",
                    glidedWord = "",
                    englishFirstCompletionPending = false,
                    englishCompletionUpdating = false,
                    englishNextWordsPending = false,
                    englishAutoCorrectionWord = null,
                    englishCorrectionWords = emptySet(),
                    englishPins = emptyList(),
                )
                keyRouter.resetHardwareCandidateSelection()
            }
        }
        if (hasHardwareKeyboard && hardwareCursorImmediateOnly) {
            try { currentInputConnection?.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE) } catch (_: Exception) { }
        }
        keyRouter.onEditorSelectionUpdatedForAutoCap(newSelStart, newSelEnd)
    }

    override fun onUpdateCursorAnchorInfo(info: CursorAnchorInfo) {
        if (cursorLinePending) {
            cursorLinePending = false
            val ic = currentInputConnection
            val sample = runCatching {
                "${ic?.getTextBeforeCursor(40, 0) ?: ""}${ic?.getTextAfterCursor(40, 0) ?: ""}"
            }.getOrDefault("")
            com.kingzcheung.xime.ui.keyboard.CursorLineMetrics.update(runCatching { cursorAnchorCharsPerLine(info, sample) }.getOrNull())
        }
        if (!hasHardwareKeyboard) {
            noteSoftEditorBounds(info)
            return
        }
        try {
            val anchor = resolveHardwareCursorAnchor(info)
            val editor = resolveHardwareEditorBounds(info)
            // 单行框滚动瞬间 Android 可能短暂报出不可见光标（anchor == null）；组字中保留上一有效光标，不让候选栏跳到底部。
            val effectiveAnchor = anchor ?: uiState.value.cursorAnchor.takeIf { candidateState.value.isComposing }
            uiState.value = uiState.value.copy(cursorAnchor = effectiveAnchor, editorBounds = editor)
            debugLog("Hardware cursor anchor=$effectiveAnchor (raw=$anchor) markerFlags=${info.insertionMarkerFlags}")
        } catch (e: Exception) {
            if (!candidateState.value.isComposing) {
                uiState.value = uiState.value.copy(cursorAnchor = null, editorBounds = null)
            }
            FileLogger.e(TAG, "onUpdateCursorAnchorInfo failed", e)
        }
    }

    /** 固定键盘比窗口窄时才用得上；系统不支持输入框范围（Android 13 以下）或输入框不回就照旧避让。 */
    private fun requestSoftEditorBounds() {
        if (hasHardwareKeyboard || !AndroidPlatform.cursorAnchorFilter || uiState.value.isFloatingMode) return
        currentInputConnection?.let { requestLineLayout(it) }
    }

    private fun noteSoftEditorBounds(info: CursorAnchorInfo) {
        val bounds = runCatching { resolveHardwareEditorBounds(info) }.getOrNull()
        if (bounds == softEditorBoundsOnScreen) return
        softEditorBoundsOnScreen = bounds
        // 重新上报避让：relayout 触发 traversal，onComputeInsets 按新的输入框范围算。
        if (::keyboardContainer.isInitialized && fixedCardBounds != null) keyboardContainer.requestLayout()
    }

    override fun onEvaluateFullscreenMode(): Boolean {
        return false
    }

    override fun onEvaluateInputViewShown(): Boolean {
        return !hardwareGamePassthrough
    }

    override fun onShowInputRequested(flags: Int, configChange: Boolean): Boolean {
        if (hardwareGamePassthrough && flags and android.view.inputmethod.InputMethod.SHOW_EXPLICIT != 0) {
            gameShowExplicit = true
            debugLog("Game passthrough: explicit show request package=${currentInputEditorInfo?.packageName}")
        }
        if (hardwareGamePassthrough) {
            debugLog("Game passthrough: keyboard stays hidden package=${currentInputEditorInfo?.packageName}")
            voicePillSelfShow = false
            return false
        }
        // 悬浮条状态下再点输入框：App 会再次请求弹出键盘，换回完整键盘；语音照常听写，与展开按钮相同。
        // 连续语音刚把悬浮条摆出来、还没开麦（约半秒）时，宿主跟着又发的弹键盘请求不算：应用回到输入框时可能再发一次，
        // 照旧处理会把悬浮条展开、把这次续听取消，看起来就是「没接着听」（11-12 核对代码发现，未在设备上复现）。
        if (!voicePillResumePending && !voicePillResumeScheduled &&
            voicePillExpandsOnShowRequest(uiState.value.voiceCollapsed, voicePillSelfShow, configChange)) expandFromVoicePill()
        voicePillSelfShow = false
        if (uiState.value.isCompact) hardwareToolbarWakeToken.value++
        return true
    }

    /** 底部留白按当前方向重新读（#329：横竖屏分开记），转屏和改设置时调用。 */
    private fun refreshKeyboardBottomPadding() {
        val padding = SettingsPreferences.getKeyboardBottomPaddingDp(this)
        if (uiState.value.keyboardBottomPaddingDp != padding)
            uiState.value = uiState.value.copy(keyboardBottomPaddingDp = padding)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        currentResolvedKeyboardSize = null
        clearHardwareSurfaceBounds()
        softEditorBoundsOnScreen = null
        uiState.value = uiState.value.copy(cursorAnchor = null, editorBounds = null)
        resetCursorUpdateTracking()
        updateHardwareKeyboardConnection()
        // 框架在这里用 currentInputConnection 重启输入并把它存成当前连接：给原连接，别把包装存进去。
        // 期间经原连接做的编辑不会记进光标前文字，结束后整份作废，下次照旧去读。
        TrackedInputConnection.withRawConnection { super.onConfigurationChanged(newConfig) }
        trackedConnection?.memory?.edited()
        refreshKeyboardBottomPadding()
        if (newConfig.screenWidthDp > newConfig.screenHeightDp) {
            closeToolPanel()
        }
        // Its results were sized for the old screen; rotating closes search like other panels.
        closeClipboardSearch(openBoard = false)
        applyCompactMode()
        loadDarkModePreference()
        applyWindowBackground()
        updateKeyboardGlass()
        if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
        requestHardwareCursorUpdates()
    }

    /** 引擎学习开关跟随生效中的无痕；在输入队列中执行，与按键保持先后顺序。 */
    internal val privacy = InputPrivacy { active -> inputCommands.submit { rimeEngine.setIncognito(active) } }

    internal fun applyWindowBackground() {
        val state = uiState.value
        val isDark = isDarkTheme()
        try {
            val theme = com.kingzcheung.xime.ui.theme.KeyboardThemes.getRenderingScheme(state.themeId)
            // 图片背景无法映射到 window 层，用主题主色作为导航栏/窗口兜底色；
            // solid / gradient 用解析出的键盘背景兜底色。
            val bgColor = if (theme.keyboardBackground?.type == "image") {
                com.kingzcheung.xime.ui.theme.KeyboardThemes.getPrimaryColor(state.themeId, isDark)
            } else {
                com.kingzcheung.xime.ui.theme.KeyboardThemes.getKeyboardBackgroundColor(state.themeId, isDark)
            }
            val argb = (bgColor.alpha * 255).toInt() shl 24 or
                (bgColor.red * 255).toInt() shl 16 or
                (bgColor.green * 255).toInt() shl 8 or
                (bgColor.blue * 255).toInt()
            window.window?.let { win ->
                if (state.isCompact || state.voiceCollapsed) {
                    // 硬件键盘候选栏模式：窗口透明
                    androidx.core.view.WindowCompat.setDecorFitsSystemWindows(win, false)
                    win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                    win.setDimAmount(0f)
                    win.setNavigationBarColor(android.graphics.Color.TRANSPARENT)
                } else if (state.isFloatingMode || isFloatingVoicePadActive(state)) {
                    androidx.core.view.WindowCompat.setDecorFitsSystemWindows(win, false)
                    win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                    win.setDimAmount(0f)
                    win.setNavigationBarColor(android.graphics.Color.TRANSPARENT)
                } else {
                    // 非浮动模式：参考成熟输入法 FULL 方案的背景/高度布局。
                    // 1) edge-to-edge：窗口绘制到系统导航栏后面，键盘背景（渐变/图片）可延伸到底部；
                    // 2) 窗口背景透明：键盘内容由 Compose 绘制，键盘上方露出应用内容而不是白色/主题色块；
                    // 3) 直角模式由 Compose 填充导航区；圆角模式保留透明并启用系统对比度保护。
                    androidx.core.view.WindowCompat.setDecorFitsSystemWindows(win, false)
                    win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                    win.setDimAmount(0f)
                    if (AndroidPlatform.barContrast) {
                        win.isNavigationBarContrastEnforced = SettingsPreferences.roundedKeyboardBottom(this)
                    }
                    if (AndroidPlatform.navBarColorIgnored) {
                        // Android 15 起（targetSdk 35）这个颜色系统不再画，导航区照旧由 Compose 画；只是把底色报出去，
                        // 小米「输入法全面屏优化」用它给键盘下面那条系统抬高栏上色。
                        // 无论是否开启玻璃特效，渐变皮肤取底边衔接色、大漠流金取底部偏深沙影色；底部圆角及其他图片保持透明。
                        val rounded = SettingsPreferences.roundedKeyboardBottom(this)
                        val navSurface = if (rounded) null
                            else com.kingzcheung.xime.ui.theme.resolveNavigationBarSurfaceColor(
                                state.themeId, theme.keyboardBackground, isDark, bgColor)
                        win.setNavigationBarColor(navSurface?.copy(alpha = 1f)?.toArgb() ?: android.graphics.Color.TRANSPARENT)
                    } else {
                        win.setNavigationBarColor(android.graphics.Color.TRANSPARENT)
                    }
                }
                // 状态栏底色也要透明（11-05 微信打开键盘时点图片预览，键盘收起前屏幕顶上有条黑线）：
                // 系统给输入法窗口开了 FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS，状态栏底色默认是系统主题的不透明深色。
                // 平时输入法窗口在状态栏下面，用不上；应用切到全屏（图片预览、视频）隐藏状态栏那一下，
                // 输入法窗口先长到屏幕顶上、状态栏还没退完，系统就在窗口顶上画一条状态栏高的深色底，直到键盘收起。
                win.statusBarColor = android.graphics.Color.TRANSPARENT
                if (AndroidPlatform.barContrast) win.isStatusBarContrastEnforced = false
                win.decorView?.let { decor ->
                    val controller = androidx.core.view.WindowInsetsControllerCompat(win, decor)
                    val rounded = SettingsPreferences.roundedKeyboardBottom(this)
                    val systemDark = (resources.configuration.uiMode and
                        android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                        android.content.res.Configuration.UI_MODE_NIGHT_YES
                    val colors = KeysConfigHelper.getKeyboardColors()
                    val textValue = if (isDark) colors.keyTextColorDark else colors.keyTextColor
                    val textColor = com.kingzcheung.xime.ui.theme.KeyboardThemes.getKeyTextColorOverride(state.themeId, isDark)
                        ?: androidx.compose.ui.graphics.Color(if (textValue > 0xFFFFFF) textValue else (0xFF000000L or textValue))
                    controller.isAppearanceLightNavigationBars =
                        com.kingzcheung.xime.ui.keyboard.useDarkNavigationIcons(rounded, systemDark, textColor.luminance())
                }
                // setDecorFitsSystemWindows(false) 后必须重新分发 insets，
                // 否则 onApplyWindowInsets 不会触发、底部导航栏高度检测不到。
                win.decorView?.requestApplyInsets()
            }
        } catch (e: Exception) {
            FileLogger.e(TAG, "applyWindowBackground failed", e)
        }
    }

    private fun applyCompactMode() {
        val current = uiState.value
        val isCompact = if (settingsPreviewEditor) settingsExample == KeyboardPanelLaunch.Example.Hardware else hardwareKeyboardDisplay.compact
        FileLogger.i(
            TAG,
            "applyCompactMode: keyboardCfg=${keyboardConfigName(resources.configuration.keyboard)}, " +
                "hasHardwareKeyboard=$hasHardwareKeyboard, isCompact=$isCompact (was ${current.isCompact})"
        )
        if (current.isCompact != isCompact) {
            if (isCompact) {
                // A keyboard may be attached while a full-screen editor/resize layer is open.
                // Those layers must not keep a full-window touch region behind the toolbar.
                cancelKeyboardResize()
                compositionEditHost.dismiss()
                // The compact toolbar has no search bar: search would stay open but unseen.
                closeClipboardSearch(openBoard = false)
                if (uiState.value.isVoiceMode) endVoiceSession()
                closeToolPanel()
                closeQuickSend()
                keyboardViewModel.closeOverlay()
                keyboardViewModel.setCandidatePageExpanded(false)
                uiState.value = uiState.value.copy(
                    isCompact = true, voiceCollapsed = false, handwritingExpanded = false, clipboardImagesExpanded = false,
                )
            } else uiState.value = uiState.value.copy(isCompact = false)
            refreshKeyboardGeometry()
            applyWindowBackground()
        }
    }

    private fun showScreenKeyboardFromHardware(route: OverlayRoute? = null) {
        if (!hasHardwareKeyboard) return
        hardwareKeyboardDisplay = hardwareKeyboardDisplay.showOnScreen()
        if (route == null) keyboardViewModel.closeOverlay() else keyboardViewModel.showOverlay(route)
        applyCompactMode()
    }

    /** Collapse only the surface: the current composing text and candidate session stay alive. */
    private fun collapseScreenKeyboardToHardwareToolbar(): Boolean {
        if (!hasHardwareKeyboard || !hardwareKeyboardDisplay.screenKeyboardRequested) return false
        hardwareKeyboardDisplay = hardwareKeyboardDisplay.collapseToToolbar()
        applyCompactMode()
        requestHardwareCursorUpdates()
        return true
    }

    private fun clearHardwareSurfaceBounds() {
        hardwareToolbarBounds.value = null
        hardwareCandidateBounds = null
        hardwarePreeditBounds = null
        hardwarePopoverBounds = null
        hardwareVoicePillBounds = null
        updateGlassSurface("hardware-toolbar", null)
        updateGlassSurface("hardware-candidates", null)
        updateGlassSurface("hardware-preedit", null)
        updateGlassSurface("hardware-popover", null)
        updateGlassSurface("hardware-voice-pill", null)
    }

    private fun updateHardwarePopoverBounds(bounds: android.graphics.Rect?) {
        val next = bounds?.takeIf { uiState.value.isCompact && !it.isEmpty }?.let { android.graphics.Rect(it) }
        if (hardwarePopoverBounds == next) return
        hardwarePopoverBounds = next
        updateGlassSurface("hardware-popover", next)
        if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
    }

    private fun updateHardwareVoicePillBounds(bounds: android.graphics.Rect?) {
        val next = bounds?.takeIf { uiState.value.isCompact && !it.isEmpty }?.let { android.graphics.Rect(it) }
        if (hardwareVoicePillBounds == next) return
        hardwareVoicePillBounds = next
        updateGlassSurface("hardware-voice-pill", next)
        if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
    }

    private fun updateHardwarePreeditBounds(bounds: android.graphics.Rect?) {
        val next = bounds?.takeIf { uiState.value.isCompact && !it.isEmpty }?.let { android.graphics.Rect(it) }
        if (hardwarePreeditBounds == next) return
        hardwarePreeditBounds = next
        updateGlassSurface("hardware-preedit", next)
        if (::keyboardContainer.isInitialized) keyboardContainer.requestLayout()
    }

    private fun updateHardwareSurfaceBounds(toolbar: Boolean, bounds: android.graphics.Rect?) {
        val current = if (toolbar) hardwareToolbarBounds.value else hardwareCandidateBounds
        val next = bounds?.takeIf { (uiState.value.isCompact || uiState.value.voiceCollapsed) && !it.isEmpty }?.let { android.graphics.Rect(it) }
        if (current == next) return
        if (toolbar) hardwareToolbarBounds.value = next else hardwareCandidateBounds = next
        updateGlassSurface(if (toolbar) "hardware-toolbar" else "hardware-candidates", next)
        // 语音悬浮条拖动中不必每帧重算触摸区（这一下手势已经归它），停稳时 onMovingChange 再算一次。
        if (::keyboardContainer.isInitialized && !(toolbar && voicePillMoving)) keyboardContainer.requestLayout()
    }

    private fun keyboardConfigName(value: Int): String = when (value) {
        android.content.res.Configuration.KEYBOARD_UNDEFINED -> "UNDEFINED"
        android.content.res.Configuration.KEYBOARD_NOKEYS -> "NOKEYS"
        android.content.res.Configuration.KEYBOARD_QWERTY -> "QWERTY"
        android.content.res.Configuration.KEYBOARD_12KEY -> "12KEY"
        else -> "UNKNOWN($value)"
    }

    private val highRefreshVote: (Boolean) -> Unit = { on -> setHighRefresh(on) }

    /**
     * 拖动期间给输入法窗口投「同分辨率最高刷新率」的票，松手撤票（见 [com.kingzcheung.xime.ui.keyboard.ImeHighRefresh]）。
     * 原来输入法窗口不投票，有的系统就按 60 帧甚至更低给，拖悬浮窗一顿一顿（用户 11-19）。
     */
    private fun setHighRefresh(on: Boolean) {
        val win = window?.window ?: return
        runCatching {
            val wanted = if (!on) 0 else {
                @Suppress("DEPRECATION")
                val display = (win.decorView.display ?: (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay)
                    ?: return
                fun android.view.Display.Mode.toMode() = com.kingzcheung.xime.ui.keyboard.ImeHighRefresh.Mode(
                    modeId, physicalWidth, physicalHeight, refreshRate)
                com.kingzcheung.xime.ui.keyboard.ImeHighRefresh.highestModeId(display.mode.toMode(),
                    display.supportedModes.map { it.toMode() }) ?: return
            }
            val lp = win.attributes
            if (lp.preferredDisplayModeId == wanted) return
            lp.preferredDisplayModeId = wanted
            win.attributes = lp
        }.onFailure { FileLogger.w(TAG, "high refresh vote failed: ${it.message}") }
    }

    private fun moveFloatingWindow(dx: Int, dy: Int) {
        window.window?.let { win ->
            val lp = win.attributes
            if (lp.gravity != (android.view.Gravity.TOP or android.view.Gravity.START)) {
                lp.gravity = android.view.Gravity.TOP or android.view.Gravity.START
            }
            lp.x = (lp.x + dx).coerceAtLeast(0)
            lp.y = (lp.y + dy).coerceAtLeast(0)
            win.attributes = lp
        }
    }

    private fun updateEnterKeyText(editorInfo: EditorInfo) {
        uiState.value = uiState.value.copy(enterKeyText = enterKeyTextFor(editorInfo))
    }

    /**
     * 关掉工具面板、快捷发送表单后回车键回到当前输入框自己的样子。原来写死“发送”，
     * 切悬浮会顺带关工具面板，同一个输入框的 ↵ 就变成了发送箭头。
     */
    internal fun editorEnterKeyText(): String = currentInputEditorInfo?.let(::enterKeyTextFor) ?: "发送"

    /** 键面和回车实际做的事同一判断（[EnterKeyAction]）：写换行就换行，写发送才发送。 */
    private fun enterKeyTextFor(editorInfo: EditorInfo): String =
        EnterKeyAction.label(editorInfo.imeOptions, appSend = SettingsPreferences.isEnterSendsEnabled(this))

    override fun onFinishInput() {
        clearSmartPunctuationState()
        keyRouter.discardPreviousAssociations()
        gameShowExplicit = false
        suspendCompositionForScreenOff()
        endGlidePreview()
        // 离开后的最后一帧仍不可输入，下一次 onStartInput 按新编辑器恢复正常行为。
        settingsPreviewPanel = null
        KeyboardPanelLaunch.previewVisible = false
        // 焦点离开输入框：不再弹出悬浮条，听写随输入会话一起结束（clearInputState）。
        noteVoicePillInterrupted(VoiceSessionEnd.FOCUS_LEAVES)
        // 没有输入框焦点时绝不开麦。
        cancelVoicePillResume()
        voicePillResumePending = false
        voicePillRestartInPlace = false
        voiceKeptAlive = false
        voicePillSelfShow = false
        debugLog("onFinishInput page=${keyboardViewModel.page.value::class.simpleName}")
        englishEditorReadCapability.clear()
        inputStallWatchdog?.stop()
        hardwareLanguageShortcuts.reset()
        cancelRightAltVoiceHold(stopActiveVoice = false)
        clipboardKeyboard.reset()
        clipboardNavigationKeys.clear()
        hardwareCandidateNavigationKeys.clear()
        glossShiftKeys.clear()
        com.kingzcheung.xime.gloss.CandidateGlossary.physicalShiftHeld.value = false
        com.kingzcheung.xime.gloss.CandidateGlossary.t9NextHeld.value = false
        clipboardRestoreCompact = false
        microphoneRestoreCompact = false
        hardwareCursorImmediateOnly = false
        // 键盘收起时重置展开全键盘状态，下次点输入框稳定回到实体键盘悬浮浮条。
        if (hasHardwareKeyboard && hardwareKeyboardDisplay.screenKeyboardRequested) {
            hardwareKeyboardDisplay = hardwareKeyboardDisplay.collapseToToolbar()
        }
        clearHardwareSurfaceBounds()
        try { currentInputConnection?.requestCursorUpdates(0) } catch (_: Exception) { }
        resetCursorUpdateTracking()
        uiState.value = uiState.value.copy(cursorAnchor = null, editorBounds = null)
        if (!lockCompositionSuspended) discardInlinePinyinBeforeFrameworkFinish()
        super.onFinishInput()
        // 离开输入框：之后在网页等处复制的不算密码框里复制的（用户 11-09）。
        privacy.endEditor()
        if (::clipboardManager.isInitialized) clipboardManager.images.dismissPresentedPreview()
        runtimeObserver?.stop()
        inlineSuggestionManager?.onFinishInput()
        val screenOff = !(getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive
        setInputLifecycleResumed(false)
        clearInputState(preserveRecentClipboard = screenOff)
        if (!(screenOff && candidateState.value.isShowingRecentClipboard)) {
            recentClipboardItemsState.value = emptyList()
        }
    }
    
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // 内存回收会让词库与语法文件的缓存页失效，之后的按键变慢；记下级别供对照。
        FileLogger.w("InputMemory", "trim level=$level")
        DictionaryPrefetch.onTrimMemory(level)
        com.kingzcheung.xime.glide.GlideLexicon.onTrimMemory(level)
        com.kingzcheung.xime.settings.StudioSkinImageManager.onTrimMemory(level)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        PairedSymbols.invalidatePendingCaretCheck()
        gameShowExplicit = false
        pendingEditorPreparation = null
        suspendCompositionForScreenOff()
        KeyboardPanelLaunch.previewVisible = false
        DictionaryPrefetch.onHide()
        // 九键换回 26 键后收起：九键词组模型读进来的页不再算在输入法头上。
        serviceScope.launch(Dispatchers.IO) { rimeEngine.releaseT9ModelIfUnused(rimeEngine.getCurrentSchema()) }
        if (!lockCompositionSuspended) discardInlinePinyinBeforeFrameworkFinish()
        // The search bar belongs to this keyboard session; leaving restores learning.
        closeClipboardSearch(openBoard = false)
        if (uiState.value.isRadicalLookupMode) schemaController.exitRadicalLookup()
        super.onFinishInputView(finishingInput)
        softEditorBoundsOnScreen = null
        runtimeObserver?.stop()
        com.kingzcheung.xime.stats.TypingStats.flush()
        com.kingzcheung.xime.association.AssociationManager.flushLearning()
        predictionManager.flushEnglishLearning()
        pendingVoiceAutoSend = false
        voiceKeptAlive = false
        noteVoicePillInterrupted(VoiceSessionEnd.FOCUS_LEAVES)
        cancelVoicePillResume()
        voiceRecognitionHandler.endInputSession()
        // 手写模型轻量，按"用键盘时加载、键盘收起后卸载"管理：输入会话结束
        // （收起键盘/焦点离开）后 [HANDWRITING_RELEASE_DELAY_MS] 内没再弹出才释放，:inference 侧同步卸载模型；
        // 未初始化时 release() 幂等空操作。以前收起立刻卸载：游戏里发一句收一次键盘，下一句第一个字
        // 写完才在识别里重新加载，:inference 进程这时多半已被游戏挤掉，冷启动几秒才出字（11-23 横屏游戏手写）。
        mainHandler.removeCallbacks(releaseHandwritingWhileHidden)
        mainHandler.postDelayed(releaseHandwritingWhileHidden, HANDWRITING_RELEASE_DELAY_MS)
        // 词库在线更新：键盘收起后才查、才部署，打字时不联网也不重编词库；每天最多一次。
        com.kingzcheung.xime.settings.CellWordAutoUpdate.onKeyboardHidden(this)
        // 滑行轨迹累计满 50 条后在键盘收起空闲时段自动后台验证调参，仅在留出验证集提升时生效。
        if (com.kingzcheung.xime.glide.PersonalGlideCalibration.shouldAutoTune()) {
            com.kingzcheung.xime.glide.PersonalGlideCalibration.markAutoTuned()
            val app = applicationContext
            val schemaId = uiState.value.currentSchemaId.ifBlank { SettingsPreferences.getCurrentSchema(app) }
            serviceScope.launch(Dispatchers.IO) {
                runCatching { com.kingzcheung.xime.glide.PersonalGlideCalibration.tuneForSchema(app, schemaId) }
            }
        }
    }

    /** 键盘收起一段时间仍没弹出：卸载手写模型；见 [onFinishInputView]。 */
    private val releaseHandwritingWhileHidden = Runnable {
        com.kingzcheung.xime.handwriting.HandwritingEngine.release()
    }

    /** 键盘收起后真正拆掉玻璃模糊窗口；见 [onWindowHidden]。 */
    private val hideGlassBlurWindows = Runnable {
        glassWindowVisible = false
        glassBlurWindows.values.forEach { it.setVisible(false) }
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        resizeInsetsFreeze.forget()
        gameShowExplicit = false
        backgroundMotionWindowShown.value = false
        imeWindowShown = false
        inputStallWatchdog?.stop()
        HeapReclaim.onKeyboardHidden()
        KeyboardPanelLaunch.previewVisible = false
        voiceKeptAlive = false
        // 独立语音悬浮窗已摘除：键盘收起时若开启连续语音先记下续听，再立即结束本次录音并释放麦克风。
        cancelRightAltVoiceHold(stopActiveVoice = false)
        noteVoicePillInterrupted(VoiceSessionEnd.APP_HIDES_KEYBOARD)
        voiceRecognitionHandler.endInputSession()
        com.kingzcheung.xime.speech.AsrBackendFactory.keyboardHidden()
        // 玻璃模糊窗口晚 1 秒再拆：onWindowHidden 时系统的下滑收起动画才开始播，立刻拆掉的话，
        // 下滑那一段键盘后面没有模糊，应用的字清清楚楚透出来，看着就是「闪一下」。模糊窗口是输入法窗口的
        // 子窗口，键盘收完会跟着一起藏，晚拆不会多露一块；1 秒内又弹出来（切聊天框）就直接接着用，不重建。
        mainHandler.removeCallbacks(hideGlassBlurWindows)
        deferGlassBlurUntilHidden = false
        mainHandler.postDelayed(hideGlassBlurWindows, GLASS_BLUR_HIDE_DELAY_MS)
        // 收起动画放完、收起时要清的界面状态重组完，再让界面停下（见 [quietHiddenKeyboard]）。
        mainHandler.removeCallbacks(quietHiddenKeyboard)
        mainHandler.postDelayed(quietHiddenKeyboard, HIDDEN_QUIET_DELAY_MS)
        // 键盘收起时重置展开全键盘状态，下次点输入框稳定回到实体键盘悬浮浮条。
        if (hasHardwareKeyboard && hardwareKeyboardDisplay.screenKeyboardRequested) {
            hardwareKeyboardDisplay = hardwareKeyboardDisplay.collapseToToolbar()
        }
        clearHardwareSurfaceBounds()
        if (::clipboardManager.isInitialized) clipboardManager.images.dismissPresentedPreview()
        if (::clipboardManager.isInitialized) clipboardManager.images.setKeyboardVisible(false)
        runtimeObserver?.stop()
        clipboardSyncBridge?.setKeyboardVisible(false)
        cancelKeyboardResize()
        // 菜单页点设置跳转时不在点击瞬间关菜单（避免闪出底层按键），等键盘真正收起后再静默复位菜单页。
        if ((keyboardViewModel.page.value as? com.kingzcheung.xime.keyboard.KeyboardPage.Overlay)?.route == OverlayRoute.Menu) {
            keyboardViewModel.closeOverlay()
        }
        clearInputState(preserveRecentClipboard = true)
        // 手动切到的数字面板只算这一次输入：收起键盘就回到主键盘，下次弹出（同一个框或别的框）不再停在数字面板（#334）。
        // 数字框（自动数字面板）、剪贴板表情这些覆盖页不动。
        if (lastStartWantedNumberPanel != true && keyboardViewModel.page.value.let {
                it is com.kingzcheung.xime.keyboard.KeyboardPage.Panel && it.type == com.kingzcheung.xime.keyboard.PanelType.NUMBER })
            keyboardViewModel.resetKeyboard(uiState.value.isAsciiMode,
                uiState.value.currentSchemaId.ifBlank { SettingsPreferences.getCurrentSchema(this) })
        if (!candidateState.value.isShowingRecentClipboard) {
            recentClipboardItemsState.value = emptyList()
        }
        // 键盘隐藏时重置快捷发送表单临时态：表单开启状态下直接隐藏键盘（未走 onClose）
        // 会把 showQuickSendForm 残留到下次弹窗，候选栏上方渲染出残留表单背景造成遮挡；
        // 回车键文案也需一并还原（打开表单时被改为"换行"）。
        closeQuickSend()
    }

    /**
     * 挂上写左右范围的监听（[ImeSideInsetsHook]）。窗口第一次显示时还没 attach（第一轮遍历才 attach），
     * 这时排到 attach 之后再挂；已经挂在同一个窗口上就什么都不做。
     */
    private fun installImeSideInsetsHook() {
        if (!com.kingzcheung.xime.platform.AndroidPlatform.windowInsetTypes) return
        val decor = window.window?.decorView ?: return
        if (decor.isAttachedToWindow) imeSideInsetsHook.install(decor)
        else decor.post { imeSideInsetsHook.install(decor) }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        installImeSideInsetsHook()
        // 键盘重新弹出：上次收起时没收到的 Shift 抬起不再算按住（否则候选一直中英对调，空格上屏英文）。
        com.kingzcheung.xime.gloss.CandidateGlossary.physicalShiftHeld.value = false
        backgroundMotionWindowShown.value = true
        imeWindowShown = true
        if (uiState.value.isCompact) hardwareToolbarWakeToken.value++
        wakeHiddenKeyboard()
        inputStallWatchdog?.start()
        HeapReclaim.onKeyboardShown()
        com.kingzcheung.xime.settings.CellWordAutoUpdate.onKeyboardShown()
        KeyboardPanelLaunch.previewVisible = settingsPreviewEditor
        mainHandler.removeCallbacks(hideGlassBlurWindows)
        deferGlassBlurUntilHidden = false
        glassWindowVisible = true
        if (glassConfig.enabled) {
            glassBlurWindows.values.forEach { it.setVisible(true) }
        } else {
            // 1 秒内重新弹出且玻璃已关闭：直接拆掉上一次延后残留的模糊子窗，不再先 show 再 mute。
            glassBlurWindows.values.forEach { it.setVisible(false) }
        }
        startVoiceAfterPermission()
        // 连续语音：同一输入框内收起再弹起键盘（不走 onStartInput）时自动重新开麦。
        if (!settingsPreviewEditor && !uiState.value.isCompact && !uiState.value.isVoiceMode &&
            voicePillResumeEnabled() && voicePillResume.appliesTo(currentInputEditorInfo?.packageName) &&
            voicePillResumeFieldAllowedOrAudioSettling()) {
            voicePillResumePending = false
            scheduleVoicePillResume()
        }
        requestHardwareCursorUpdates()
        startRuntimeObservation()
        // 键盘弹出时对比系统取色与缓存的动态主题色，壁纸取色变化则重建主题并热更新 UI。
        // 每次弹出只做两次资源读取对比，取色未变时零成本。
        KeyboardThemes.refreshDynamicSchemes(this)
        clipboardSyncBridge?.setKeyboardVisible(true)
        // 短信弹窗里点「复制」时键盘被盖住，回来时输入框没变、不走 onStartInput，键盘重新显示时补读那一条。
        syncRecentClipboardPreview(readMissed = true)
        if (::clipboardManager.isInitialized) clipboardManager.images.setKeyboardVisible(true)
    }

    /** 同步校验候选栏最近剪贴板预览：有效则保持/回填，过期或已消费则清除。 */
    internal fun syncRecentClipboardPreview(
        readMissed: Boolean = false,
        allowDuringActiveCommand: Boolean = false,
    ) {
        if (!::clipboardManager.isInitialized) return
        runCatching {
            if (readMissed) clipboardManager.readMissedCopy()
            val cur = candidateState.value
            val inputPending = if (allowDuringActiveCommand) {
                inputCommands.hasQueuedCommands
            } else {
                inputCommands.hasPendingCommands
            }
            if (!canShowClipboardSuggestions(cur.isComposing, cur.pendingEnglishText, inputPending)) return
            val hasNonClipboardCandidates = !cur.isShowingRecentClipboard &&
                (cur.candidates.isNotEmpty() || cur.associationCandidates.isNotEmpty() || cur.favoriteMatches.isNotEmpty())
            if (hasNonClipboardCandidates) return
            val showCopied = com.kingzcheung.xime.clipboard.clipboardShowsInCandidateBar(this)
            val items = clipboardManager.getRecentItems(30, includeCopied = showCopied)
            val recentImage = clipboardManager.images.preview.value?.takeIf {
                showCopied && it.timestamp >= (items.maxOfOrNull { item -> item.timestamp } ?: 0)
            }
            val smsText = clipboardManager.verificationCode.value?.text
            val seen = Triple(items, recentImage, smsText)
            val hasClipboardPreview = items.isNotEmpty() || recentImage != null
            if (seen == clipboardBarSeen && hasClipboardPreview == cur.isShowingRecentClipboard) return
            clipboardBarSeen = seen
            if (hasClipboardPreview) {
                recentClipboardItemsState.value = items
                val presentation = clipboardBarPresentation(items)
                candidateState.value = cur.copy(
                    candidates = presentation.shownTexts,
                    clipboardExtractedCount = presentation.extractedCount,
                    clipboardDualItems = presentation.isDualItems,
                    clipboardImage = recentImage,
                    smsVerificationCode = smsText,
                    candidateComments = emptyList(),
                    isShowingRecentClipboard = presentation.choices.isNotEmpty() || recentImage != null,
                )
            } else if (cur.isShowingRecentClipboard) {
                recentClipboardItemsState.value = emptyList()
                candidateState.value = cur.copy(
                    candidates = emptyList(),
                    clipboardImage = null,
                    clipboardExtractedCount = 0,
                    clipboardDualItems = false,
                    smsVerificationCode = null,
                    candidateComments = emptyList(),
                    isShowingRecentClipboard = false,
                    candidateActions = emptyList(),
                )
            }
        }
    }

    /**
     * 第一次点麦克风弹系统授权，允许后回到输入框时直接开始语音（2026-10-31 平板新装：原来要再点一次）。
     * 和点麦克风走同一条路；已经在语音中、或这个输入框不许语音时不开。
     */
    private fun startVoiceAfterPermission() {
        if (settingsPreviewEditor) return
        if (!com.kingzcheung.xime.util.PermissionHelper.takeVoiceAfterGrant(this)) return
        mainHandler.post {
            if (!settingsPreviewEditor && !uiState.value.isVoiceMode) keyboardCallbacks?.onVoiceStickyToggle?.invoke()
        }
    }



    /** 设置页要求打开的键盘调节／排列面板：只在本应用的输入框里打开，与菜单入口走同一条路。 */
    private fun openPendingKeyboardPanel() {
        if (!settingsPreviewEditor || !KeyboardPanelLaunch.previewVisible || keyboardCallbacks == null) return
        val panel = KeyboardPanelLaunch.take(settingsPreviewPanel ?: return) ?: return
        mainHandler.post {
            if (!settingsPreviewEditor || !KeyboardPanelLaunch.previewVisible || settingsPreviewPanel != panel) return@post
            when (panel) {
                KeyboardPanelLaunch.Panel.RESIZE -> if (!uiState.value.showKeyboardResize) keyboardCallbacks?.onKeyboardResize?.invoke()
            }
        }
    }
    
    /** Service 持有的预编辑 / 局部改词 / 笔画筛选会话桥接器，按 inputSessionId 自动隔离过期闭包。 */
    internal val compositionEditHost: CompositionEditHost by lazy {
        CompositionEditHost { uiState.value.inputSessionId }
    }

    private var t9ControllerCreated = false

    /**
     * Service 直接拥有的权威 T9 控制器：与共享输入 FIFO 同寿命，实体键盘冷启动或紧凑模式
     * 无需等待软键盘 Compose 挂载即可直接响应 T9 选词、编码刷新与复位。
     */
    internal val t9Controller: com.kingzcheung.xime.rime.T9InputController by lazy {
        t9ControllerCreated = true
        com.kingzcheung.xime.rime.T9InputController(
            inputAdmissionTicket = {
                inputReadiness.ticket() ?: null.also { noteInputDropped("t9_no_ticket") }
            },
            captureInputContext = keyRouter::captureInputContext,
            inputCommands = inputCommands,
            leftContext = ::t9LeftContext,
            onUnconsumedDelete = { hold -> keyRouter.processDeleteKey(hold) },
            onCompositionRefresh = { composition, injections ->
                sessionController.applyComposition(composition, emptyList(), injections)
            },
            onRightCommitUndone = ::handleT9RightCommitUndone,
            candidateTransform = candidateTransform::transformForT9,
        )
    }

    internal fun t9LeftContext(): String? =
        if (uiState.value.inputTarget.isInternal || candidateState.value.inputText.isNotEmpty() || t9PartialSegments.isNotEmpty() || isSecretEditor()) null
        else runCatching { currentInputConnection?.getTextBeforeCursor(16, 0)?.toString() }.getOrNull()

    internal fun handleT9RightCommitUndone(count: Int) {
        if (!uiState.value.inputTarget.isInternal &&
            TerminalEditor.inputTextLocation(this) == SettingsPreferences.INPUT_TEXT_INPUT_BOX) {
            endComposingInputBox()
        }
        val removed = t9PartialSegments.rollbackPartialSegments(count)
        if (removed.isNotEmpty()) {
            uiState.value = uiState.value.copy(
                t9RightCandidateSelectedCount =
                    (uiState.value.t9RightCandidateSelectedCount - removed.size).coerceAtLeast(0L),
                t9SelectedCandidatePinyin = "",
            )
        }
    }

    internal suspend fun selectT9RightCandidate(
        pinyin: String?,
        text: String?,
        textLength: Int,
        revision: Long,
    ): Boolean? = if (pinyin.isNullOrBlank()) {
        t9Controller.onRightCandidateSelectedByDirectCommit(revision)
    } else {
        t9Controller.onRightCandidateSelected(pinyin, text, textLength, revision)
    }

    private fun synchronizeKeyboardInputSession() {
        keyboardViewModel.attachServiceT9Controller(t9Controller)
        val state = uiState.value
        compositionEditHost.clearIfSessionChanged(state.inputSessionId)
        keyboardViewModel.synchronizeInputSession(
            state.inputSessionId, state.t9ResetSignal, state.isAsciiMode, state.currentSchemaId,
        )
    }

    /**
     * A new editor generation, for a new field ([onStartInput]) and for the end of input
     * ([clearInputState]) alike: queued work of the old field is refused, its pending candidate
     * commit is dropped and its voice input session ends, releasing the microphone. Each caller
     * then gives [InputUIState.inputSessionId] a new value once its own cleanup is done.
     */
    private fun newInputGeneration(keepVoice: Boolean = false) {
        inputReadiness.newEditorSession()
        compositionEditHost.clear()
        keyRouter.discardPendingCandidateCommit()
        if (!keepVoice) voiceRecognitionHandler.endInputSession()
    }

    /**
     * What the new field allows, read from [attribute] in one place: learning and plugin events
     * ([privacy]), completions ([editorRestricted], [editorSecret]) and literal field input
     * ([editorInputPolicy], whose language/schema presentation is returned).
     */
    /** uiState 的方案已换、空格上的方案名还是旧的；输入框准备好后重读名字。只在主线程读写。 */
    internal var schemaNameStale = false

    private fun beginEditorField(attribute: EditorInfo?, restarting: Boolean): EditorSessionPresentation {
        // 敏感输入框（密码等）判定；插件派发读同一结果，这里只重置 composing 去重
        pluginEvents.onStartInput()
        val wasPrivate = com.kingzcheung.xime.settings.IncognitoState.active
        privacy.beginEditor(attribute)
        if (!wasPrivate && com.kingzcheung.xime.settings.IncognitoState.active) {
            voiceRecognitionHandler.endInputSession()
        }
        // 受限输入框判定（密码/终端/NO_SUGGESTIONS）：供英文联想等补全功能短路
        editorRestricted = EditorInfoClassifier.isRestrictedEditor(attribute)
        // 秘密输入框判定（密码/终端，不含 NO_SUGGESTIONS）：英文联想/回删替换的禁用线
        editorSecret = EditorInfoClassifier.isSecretEditor(attribute)
        TerminalEditor.active = EditorInfoClassifier.isTerminalEditor(attribute)
        return editorInputPolicy.begin(attribute, restarting, uiState.value.isAsciiMode, uiState.value.currentSchemaId,
            addressEnglish = SettingsPreferences.getPrefsPublic(this).getBoolean(
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.ADDRESS_FIELDS_ENGLISH_KEY, true))
    }

    private fun clearInputState(preserveRecentClipboard: Boolean = false) {
        deleteDragGeneration++
        deleteDragActive.value = false
        newInputGeneration()
        if (uiState.value.handwritingExpanded) uiState.value = uiState.value.copy(handwritingExpanded = false)
        if (uiState.value.voiceCollapsed) uiState.value = uiState.value.copy(voiceCollapsed = false)
        voicePillByUser = false
        voiceStopRequested = false
        voiceFieldHadText = false
        voiceKeyboardDeletionUntilMs = 0L
        voicePillPackage = null
        // 即使 Compose 在隐藏时尚未销毁，旧手写回调也不能再写入宿主。
        SentenceEditPairLearning.discardSession(uiState.value.inputSessionId)
        uiState.value = uiState.value.copy(inputSessionId = System.nanoTime())
        closeToolPanel()
        // 输入会话结束：关闭残留的面板页面（表情/符号等 overlay），
        // 避免下次键盘弹出时在候选栏上方渲染上次的面板背景
        var page = keyboardViewModel.page.value
        while (page is com.kingzcheung.xime.keyboard.KeyboardPage.Overlay) {
            keyboardViewModel.closeOverlay()
            page = keyboardViewModel.page.value
        }
        calculatorEngine.clear()
        keyRouter.englishAutoSpace.disarm()
        keyRouter.englishAutoCorrectTracker.resetForSession()
        if (!lockCompositionSuspended) inputCommands.submit { rimeEngine.clearQueuedComposition(); rimeEngine.clearQueuedT9Composition() }
        t9PartialSegments.clear()
        // 录音已在本方法入口停止；这里仅重置语音 UI。
        if (uiState.value.isVoiceMode || voiceRecordingStarted) {
            isTrackingVoiceButtons = false
            voiceRecordingStarted = false
            TerminalEditor.voiceActive = false
            voiceAmplitudeState.floatValue = 0f
            uiState.value = uiState.value.copy(
                isVoiceMode = false,
                voiceSticky = false,
                spaceVoiceContinuousOverride = if (temporaryVoiceContinuous && voicePillResume.armed) true else null,
                voiceButtonState = VoiceButtonState(),
                voiceRecognitionState = RecognitionState.IDLE,
                voiceModelLoading = false,
                voiceRecognizedText = "",
                voiceAmplitude = 0f
            )
            keyboardViewModel.exitVoice()
        }
        uiState.value = uiState.value.copy(
            t9ResetSignal = uiState.value.t9ResetSignal + 1,
            t9RightCandidateSelectedCount = 0,
            t9SelectedCandidatePinyin = ""
        )
        synchronizeKeyboardInputSession()
        if (!lockCompositionSuspended) {
            sessionController.resetGlideTracking()
            val keepClipboard = preserveRecentClipboard && candidateState.value.isShowingRecentClipboard
            candidateState.value = candidateState.value.copy(
                candidates = if (keepClipboard) candidateState.value.candidates else emptyList(),
                candidateComments = emptyList(),
                inputText = "",
                // 编码也清掉：留着的话九键下一串借它当编码显示（11-10 录屏：英文 stamping 挂在九键气泡上不走）。
                preeditText = "",
                isComposing = false,
                glideUnderlineRanges = emptyList(),
                isShowingRecentClipboard = keepClipboard,
                associationCandidates = emptyList(),
                pendingEnglishText = "",
                favoriteMatches = emptyList(),
                englishFirstCompletionPending = false,
                englishCompletionUpdating = false,
                englishNextWordsPending = false,
                englishAutoCorrectionWord = null,
                englishCorrectionWords = emptySet(),
                englishPins = emptyList(),
                hasNextPage = false,
                hasPrevPage = false,
                englishReplaceSupported = true,
                candidateActions = emptyList()
            )
        }
        if (!lockCompositionSuspended) endComposingInputBox()
    }

    /**
     * 输入框是否存在 IME 写入的 composing 区域（拼音编码回显 / 语音识别临时文本）。
     * Android 无法查询宿主编辑器的 composing 状态，由写入点主动标记。
     */
    internal val inlineComposition = InlineCompositionTracker()
    internal val glideInputPreview by lazy {
        GlideInputPreview(
            connection = { editorConnection() }, session = { uiState.value.inputSessionId },
            baseline = { inlineComposition.text.takeIf { inlineComposition.active } },
            canStart = { !uiState.value.inputTarget.isInternal && !isSecretEditor() && !isTerminalEditor() &&
                !compositionEditHost.isInSentenceEdit &&
                (!inlineComposition.active || inlineComposition.text?.let { inlineComposition.caret == it.length } == true) },
            mark = { markInputBoxComposing(it) },
            owns = { inlineComposition.active && inlineComposition.text == it && inlineComposition.caret == it.length },
            clear = { endComposingInputBox() },
            existingRanges = { candidateState.value.glideUnderlineRanges },
        )
    }
    private val glidePreviewRouter by lazy {
        GlidePreviewRouter(
            session = { uiState.value.inputSessionId },
            useInputBox = { TerminalEditor.inputTextLocation(this) == SettingsPreferences.INPUT_TEXT_INPUT_BOX },
            input = glideInputPreview::show, clearInput = glideInputPreview::end,
            candidate = { glideCandidatePreview.value = it },
        )
    }
    internal fun showGlideEnglishPreview(preview: com.kingzcheung.xime.ui.keyboard.GlideEnglishPreview, session: Long) {
        if (session != uiState.value.inputSessionId) return
        if (englishGlidePreviewHeld) { glidePreviewSequence++; englishGlidePreviewHeld = false }
        glideEnglishPreview.value = preview
        glidePreviewRouter.show(preview.text, session)
    }
    @Volatile private var glidePreviewSequence = 0L
    private var englishGlidePreviewHeld = false
    private var glidePreviewGesture = -1
    private var glidePreviewRevision = 0L
    internal fun showGlidePreviewCode(code: String, session: Long, gesture: Int) {
        if (session != uiState.value.inputSessionId) return
        // 局部修改期间输入框由 ImeSentenceEditor 预览控制，不启动整句滑行预览，防止覆写并清空后续滑行码。
        if (compositionEditHost.isInSentenceEdit) return
        if (gesture != glidePreviewGesture) {
            glidePreviewGesture = gesture
            glidePreviewRevision = rimeEngine.glidePreviewRevision()
        }
        val revision = glidePreviewRevision
        val seq = ++glidePreviewSequence
        if (code.isEmpty()) return
        if (uiState.value.isRadicalLookupMode) {
            schemaController.previewRadicalGlideCode(
                code = code,
                isCurrent = { seq == glidePreviewSequence && session == uiState.value.inputSessionId && uiState.value.isRadicalLookupMode },
            ) { shown ->
                glideRimePreview.value = shown
                if (TerminalEditor.inputTextLocation(this@XimeInputMethodService) == SettingsPreferences.INPUT_TEXT_INPUT_BOX)
                    glideInputPreview.showComplete(shown.preeditText, session)
                else glideInputPreview.end()
            }
            return
        }
        keyRouter.postRimeJob("glide_preview") {
            if (seq != glidePreviewSequence) return@postRimeJob
            val result = rimeEngine.glidePreview(code, revision)
            if (result == null) {
                withContext(Dispatchers.Main) {
                    if (seq == glidePreviewSequence && session == uiState.value.inputSessionId &&
                        !rimeEngine.isCandidateRevisionCurrent(revision)) {
                        glideRimePreview.value = null
                        glideInputPreview.end()
                    }
                }
                return@postRimeJob
            }
            val transformed = candidateTransform.transformFor(result)
            val shown = (transformed?.let { result.copy(candidates = it.candidates.toTypedArray()) } ?: result).let {
                it.copy(preeditText = com.kingzcheung.xime.rime.editablePreeditText(
                    it.preeditText, uiState.value.currentSchemaId, it.isAsciiMode))
            }
            withContext(Dispatchers.Main) {
                if (seq != glidePreviewSequence || session != uiState.value.inputSessionId ||
                    !rimeEngine.isCandidateRevisionCurrent(revision)) return@withContext
                glideRimePreview.value = shown
                if (TerminalEditor.inputTextLocation(this@XimeInputMethodService) == SettingsPreferences.INPUT_TEXT_INPUT_BOX)
                    glideInputPreview.showComplete(shown.preeditText, session)
                else glideInputPreview.end()
            }
        }
    }
    internal fun endGlidePreview() {
        glidePreviewSequence++
        glidePreviewGesture = -1
        glideRimePreview.value = null
        glideEnglishPreview.value = null
        englishGlidePreviewHeld = false
        glidePreviewRouter.end()
    }

    internal fun holdGlidePreview(): Long? {
        val token = ++glidePreviewSequence
        return token.takeIf { glideRimePreview.value != null }
    }

    internal fun holdEnglishGlidePreview(): Long? {
        if (glideEnglishPreview.value == null) return null
        val token = ++glidePreviewSequence
        englishGlidePreviewHeld = true
        return token
    }

    internal fun heldEnglishGlidePreview(): Long? =
        glidePreviewSequence.takeIf { englishGlidePreviewHeld && glideEnglishPreview.value != null }

    internal fun clearHeldEnglishGlideInput(token: Long) {
        if (englishGlidePreviewHeld && token == glidePreviewSequence) glidePreviewRouter.end()
    }

    internal fun isGlidePreviewHeld(token: Long): Boolean = token == glidePreviewSequence

    internal fun noteAtomicGlideCommit(delivered: String) {
        if (inlineComposition.text != null) inlineComposition.ended()
        if (isSecretEditor()) return
        pluginEvents.onTextCommitted(delivered, isPaste = false)
        typingStatsSource().let { source ->
            com.kingzcheung.xime.stats.TypingStats.onCommit(delivered, isPaste = false, source, softKeyboard = !hasHardwareKeyboard,
                combo = typingStatsCombo(source, !hasHardwareKeyboard))
        }
    }

    internal fun finishGlidePreview(token: Long, keepComposition: Boolean) {
        if (token != glidePreviewSequence) return
        if (keepComposition) glideInputPreview.release() else glideInputPreview.end()
        glideRimePreview.value = null
        glideEnglishPreview.value = null
        englishGlidePreviewHeld = false
        glidePreviewGesture = -1
        glidePreviewSequence++
    }

    private var lockCompositionSuspended = false

    private fun refreshLockResumedCandidates() {
        val session = uiState.value.inputSessionId
        val schema = uiState.value.currentSchemaId
        val input = candidateState.value.inputText
        keyRouter.postRimeJob("lock_resume_candidates") {
            val result = rimeEngine.readQueuedResult()
            val matches = result != null && result.inputText == input && !result.isAsciiMode
            if (!matches || result == null) return@postRimeJob
            val transformed = candidateTransform.transformFor(result)
            withContext(Dispatchers.Main) {
                if (uiState.value.inputSessionId != session || uiState.value.currentSchemaId != schema ||
                    !rimeEngine.isCandidateRevisionCurrent(result.engineRevision)) return@withContext
                sessionController.updateUIWithResult(
                    transformed?.let { result.copy(candidates = it.candidates.toTypedArray()) } ?: result,
                    transformed?.actions ?: emptyList(), updateInputBoxComposition = false)
            }
        }
    }

    private fun suspendCompositionForScreenOff() {
        if (lockCompositionSuspended) return
        val state = uiState.value
        if (!(getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive &&
            state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN &&
            !state.isAsciiMode && !state.inputTarget.isInternal && !isSecretEditor() && !isTerminalEditor() &&
            !state.isVoiceMode && !voiceRecordingStarted && candidateState.value.isComposing &&
            inlineComposition.active && !inlineComposition.text.isNullOrEmpty() && lastEditorIdentity != null &&
            TerminalEditor.inputTextLocation(this) == SettingsPreferences.INPUT_TEXT_INPUT_BOX) {
            lockCompositionSuspended = true
        }
    }
    /** 上一个输入框（包名、fieldId、inputType），判断重启输入是否仍是同一个框。 */
    private var lastEditorIdentity: Triple<String?, Int, Int>? = null
    /**
     * 宿主最近报来的折叠光标和它之前的一个（没有或有选区时为 -1）：听写中宿主重启输入框后，用来把光标放回原处。
     * 宿主重设文字时「光标到开头」那条可能先于重启送到，所以多留一个。
     */
    private var voiceHostCaret = -1
    private var voiceHostCaretBefore = -1

    /** 标记刚向输入框写入了 composing 文本；拼音编码同时记下文字（语音 partial 不记）。 */
    internal fun markInputBoxComposing(text: String? = null) {
        inlineComposition.shown(text)
    }

    /** 输入框里的光标已挪到读音第 [offset] 个字后面（日语光标在读音中间）。 */
    internal fun moveInlineCompositionCaret(offset: Int) = inlineComposition.moveCaret(offset)

    internal fun inlinePinyinText(): String? = inlineComposition.text

    internal fun inlinePinyinCaret(): Int = inlineComposition.caret

    /**
     * 批编辑前预定位当前组合区在宿主全文里的绝对起点（`startOffset + start`）。
     * 必须在 `beginBatchEdit()` 之前调用：Compose `RecordingInputConnection`、WebView 等缓冲型连接在批内
     * 不会立刻把 `setComposingText` 落到快照，若在批内再调 `getExtractedText` 会读到旧文本导致校验失败、
     * 视觉光标滞留编码末尾。由于 `setComposingText` 只替换当前组合区，起点在替换前后不变。
     */
    internal fun resolveInlineCompositionSpanStart(expectedText: String? = inlineComposition.text): Int? {
        val code = expectedText ?: return null
        if (inlineComposition.text != code) return null
        val ic = currentInputConnection ?: return null
        val value = runCatching {
            ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        }.getOrNull()
        if (value != null && value.startOffset >= 0 && value.text != null) {
            val content = value.text
            val sel = value.selectionStart
            if (sel in 0..content.length && sel == value.selectionEnd) {
                val localStart = sel - inlineComposition.caret
                if (localStart >= 0 && localStart + code.length <= content.length &&
                    content.subSequence(localStart, localStart + code.length).toString() == code) {
                    return value.startOffset + localStart
                }
            }
            val knownStart = inlineComposition.start
            if (knownStart >= 0) {
                val localKnown = knownStart - value.startOffset
                if (localKnown >= 0 && localKnown + code.length <= content.length &&
                    content.subSequence(localKnown, localKnown + code.length).toString() == code) {
                    return knownStart
                }
            }
        }
        return inlineComposition.start.takeIf { it >= 0 }
    }

    /** Move only within the composing text we just wrote, leaving surrounding text untouched. */
    internal fun placeInlinePinyinCaret(text: String, offset: Int, prelocatedSpanStart: Int? = null): Boolean {
        if (inlineComposition.text != text || offset !in 0..text.length) return false
        if (offset == inlineComposition.caret) return true
        val ic = currentInputConnection ?: return false
        if (prelocatedSpanStart != null && prelocatedSpanStart >= 0) {
            val position = prelocatedSpanStart + offset
            if (!ic.setSelection(position, position)) return false
            inlineComposition.moveCaret(offset)
            return true
        }
        val value = runCatching { ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) }.getOrNull() ?: return false
        val content = value.text ?: return false
        val sel = value.selectionStart
        if (value.startOffset < 0 || sel !in 0..content.length || sel != value.selectionEnd) return false
        val start = sel - inlineComposition.caret
        if (start < 0 || start + text.length > content.length ||
            content.subSequence(start, start + text.length).toString() != text) return false
        if (!ic.setSelection(value.startOffset + start + offset, value.startOffset + start + offset)) return false
        inlineComposition.moveCaret(offset)
        return true
    }

    internal fun hasInlinePinyinCaretInside(): Boolean = inlineComposition.text?.let {
        inlineComposition.caret < it.length
    } == true

    internal fun keepInlineEditCaret(text: String): Boolean =
        inlineComposition.text == text && inlineComposition.caret < text.length

    /** 编辑时保留已显示文字，同时清理标志，避免稍后把选区当 composing 删除。 */
    internal fun finishComposingInputBoxKeepingText() {
        currentInputConnection?.finishComposingText()
        inlineComposition.ended()
    }

    /**
     * 框架结束或重建输入连接时会把组合区定格成普通文字。未完成的拼音编码不是用户要的文字：
     * 收起键盘、离开输入框前先撤掉，与编码显示在候选栏时一致（语音临时文本由语音收尾处理）。
     */
    private fun discardInlinePinyinBeforeFrameworkFinish() {
        if (inlineComposition.text != null) endComposingInputBox()
    }

    /** Point the native cursor into our composing text only, never into surrounding prose. */
    internal fun showInlineEditCaret(frame: com.kingzcheung.xime.rime.PinyinEditSession) {
        applyInlineEditCaret(frame, prelocatedSpanStart = null)
    }

    /** 已知批前组合区起点 [prelocatedSpanStart] 时跳过批内 getExtractedText，直接设回光标，兼容缓冲型 InputConnection。 */
    internal fun showInlineEditCaretAt(
        frame: com.kingzcheung.xime.rime.PinyinEditSession,
        prelocatedSpanStart: Int?,
    ): Boolean = applyInlineEditCaret(frame, prelocatedSpanStart)

    private fun applyInlineEditCaret(
        frame: com.kingzcheung.xime.rime.PinyinEditSession,
        prelocatedSpanStart: Int?,
    ): Boolean {
        val code = inlineComposition.text ?: return false
        if (uiState.value.inputTarget.isInternal || TerminalEditor.inputTextLocation(this) != SettingsPreferences.INPUT_TEXT_INPUT_BOX) return false
        val offset = frame.inlineOffset(code) ?: return false
        if (offset == inlineComposition.caret) return true
        val ic = currentInputConnection ?: return false
        if (prelocatedSpanStart != null && prelocatedSpanStart >= 0) {
            val position = prelocatedSpanStart + offset
            return if (ic.setSelection(position, position)) {
                inlineComposition.moveCaret(offset)
                true
            } else false
        }
        val value = runCatching { ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest().apply {
            hintMaxChars = code.length * 2 + 2
        }, 0) }.getOrNull() ?: return false
        val content = value.text ?: return false
        val sel = value.selectionStart
        if (value.startOffset < 0 || sel !in 0..content.length || sel != value.selectionEnd) return false
        val start = sel - inlineComposition.caret
        if (start < 0 || start + code.length > content.length ||
            content.subSequence(start, start + code.length).toString() != code) return false
        val position = value.startOffset + start + offset
        return if (ic.setSelection(position, position)) {
            inlineComposition.moveCaret(offset)
            true
        } else false
    }

    /** Restore the displayed caret to the engine position after editing inside code. */
    internal fun showInlinePinyinCaret(
        snapshot: Array<String>,
        sessionId: Long,
        schema: String,
        prelocatedSpanStart: Int? = null,
    ): Boolean {
        if (uiState.value.inputSessionId != sessionId || uiState.value.currentSchemaId != schema || snapshot.size < 5) return false
        val input = snapshot[0]
        val caret = snapshot[1].toIntOrNull() ?: return false
        val confirmed = snapshot[2].toIntOrNull()?.coerceIn(0, input.length) ?: return false
        if (caret !in confirmed until input.length) return false
        val raw = com.kingzcheung.xime.rime.PinyinEditBuffer.normalized(input.drop(confirmed),
            com.kingzcheung.xime.rime.PinyinEditBuffer.keepsCase(schema))
        val prefix = snapshot[3]
        val groups = com.kingzcheung.xime.settings.InputEncodingResolver
            .mergedSpecFor(uiState.value.inputProfile.layout, schema).groups
        val reading = com.kingzcheung.xime.rime.doublePinyinEditReading(
            schema, raw, snapshot[4].removePrefix(prefix).trim(), groups
        )
        val display = com.kingzcheung.xime.rime.PinyinEditDisplay(raw, reading, groups = groups)
        val frame = com.kingzcheung.xime.rime.PinyinEditSession(sessionId, schema, input,
            input.take(confirmed), prefix, display.text, display.displayOffset(caret - confirmed), false)
        return showInlineEditCaretAt(frame, prelocatedSpanStart)
    }

    internal fun syncInlinePinyinLocation() {
        if (TerminalEditor.inputTextLocation(this) == SettingsPreferences.INPUT_TEXT_INPUT_BOX)
            sessionController.refreshInputBoxComposition()
        else discardInlinePinyinBeforeFrameworkFinish()
    }

    /**
     * 宿主在拼音组合中重启同一个输入框（文字一变就 setText、改回车键等），框架已把编码定格成普通文字。
     * 原来一律撤掉编码、清空拼音，宿主每打一个字母重启一次时就是「打一两个字母全没了」。
     * 编码原样还在原处时把它重新标成组合区，拼音、候选和引擎都不动，接着打。
     * 换了框、成了密码/网址/数字等框、不在打拼音、找不到原编码时返回 false，照原来的流程重启。
     */
    private fun resumeCompositionAfterRestart(attribute: EditorInfo?, restarting: Boolean, afterLock: Boolean = false): Boolean {
        val code = inlineComposition.text
        val ic = currentInputConnection
        val last = lastEditorIdentity
        val state = uiState.value
        if ((!restarting && !afterLock) || attribute == null || ic == null || last == null ||
            attribute.packageName.isNullOrEmpty() || attribute.packageName != last.first || attribute.fieldId != last.second ||
            (afterLock && attribute.inputType != last.third) ||
            editorInputPolicy.field.scoped || EditorFieldPolicy.from(attribute).scoped ||
            EditorInfoClassifier.isSecretEditor(attribute) || EditorInfoClassifier.isTerminalEditor(attribute) ||
            state.inputTarget.isInternal || state.isVoiceMode || voiceRecordingStarted) return false
        val inputBox = TerminalEditor.inputTextLocation(this) == SettingsPreferences.INPUT_TEXT_INPUT_BOX
        val composing = candidateState.value.isComposing
        val keysQueued = inputCommands.hasPendingCommands
        // 先用纯本地状态判定是否需要恢复：空框且无排队按键时直接返回，避免同步 IPC getTextAfterCursor(1) 阻塞主线程。
        val candidateResume = restartResume(
            inputBox = inputBox,
            inlineActive = inlineComposition.active,
            inlineText = code,
            composing = composing,
            keysQueued = keysQueued,
            caretContinues = true,
        )
        if (candidateResume == RestartResume.NONE) return false
        val selStart = attribute.initialSelStart
        val selEnd = attribute.initialSelEnd
        if (candidateResume == RestartResume.KEEP) {
            if (afterLock) return false
            val caretContinues = selStart >= 0 && selStart == selEnd && (selStart == voiceHostCaret || selStart == voiceHostCaretBefore ||
                ((if (AndroidPlatform.initialSurroundingText) attribute.getInitialTextAfterCursor(1, 0) else null)
                    ?: runCatching { ic.getTextAfterCursor(1, 0) }.getOrNull())?.isEmpty() == true)
            if (!caretContinues) return false
            // 框里没有我们写的编码，宿主的初始光标可信：之后的编码、上屏从这里接着写。
            (ic as? TrackedInputConnection)?.memory?.started(selStart, selEnd, enabled = true)
            inlineComposition.selectionReported(selStart, selEnd, -1, -1)
            continueFieldAfterRestart(attribute, restarting)
            FileLogger.w("InputLifecycle", "composition kept after restart: composing=$composing " +
                "queued=$keysQueued")
            voiceHostCaretBefore = -1
            voiceHostCaret = selStart
            return true
        }
        if (candidateResume != RestartResume.ADOPT_INLINE || code == null) return false
        val window = code.length + 1
        val before = (if (AndroidPlatform.initialSurroundingText) attribute.getInitialTextBeforeCursor(window, 0) else null)
            ?: runCatching { ic.getTextBeforeCursor(window, 0) }.getOrNull()
        val after = (if (AndroidPlatform.initialSurroundingText) attribute.getInitialTextAfterCursor(window, 0) else null)
            ?: runCatching { ic.getTextAfterCursor(window, 0) }.getOrNull()
        val region = locateResumableComposition(code, selStart, selEnd, before, after, inlineComposition.start) {
            runCatching { ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) }.getOrNull()
                ?.let { it.text to it.startOffset }
        } ?: return false
        // 新连接从未知光标开始记；重新标组合区后光标前文字混着编码，不拿来回答。
        (ic as? TrackedInputConnection)?.memory?.started(-1, -1, enabled = true)
        val adopted = runCatching {
            ic.beginBatchEdit()
            try {
                ic.setComposingRegion(region.start, region.end).also { ok ->
                    if (ok) {
                        // Android setComposingRegion 会默认给整段组合区套系统下划线；
                        // 立刻覆写带 StyleSpan(NORMAL) 与滑行区间 UnderlineSpan 的样式文本，确保锁屏解锁后不把点按编码全加上下划线。
                        val styled = sessionController.styledInputBoxComposing(code)
                        val restyled = ic.setComposingText(styled, 1)
                        val caret = (region.start + inlineComposition.caret).coerceIn(region.start, region.start + code.length)
                        if (restyled) {
                            if (caret != region.start + code.length) ic.setSelection(caret, caret)
                        } else if (selStart == selEnd && selStart in region.start..region.end && selStart != caret) {
                            ic.setSelection(caret, caret)
                        }
                    }
                }
            } finally { ic.endBatchEdit() }
        }.getOrDefault(false)
        if (!adopted) return false
        continueFieldAfterRestart(attribute, restarting)
        // 只记长度与位置，不记文字内容。
        FileLogger.w("InputLifecycle", "inline composition resumed after restart: len=${code.length} " +
            "sel=$selStart/$selEnd at=${region.start}")
        return true
    }

    /** 接着用上一个连接里的输入会话：只换成新连接的框属性，拼音、候选、队列都不动。 */
    private fun continueFieldAfterRestart(attribute: EditorInfo, restarting: Boolean) {
        lastEditorIdentity = Triple(attribute.packageName, attribute.fieldId, attribute.inputType)
        beginEditorField(attribute, restarting)
        englishEditorReadCapability.clear()
        uiState.value = uiState.value.copy(cursorAnchor = null, editorBounds = null)
        resetCursorUpdateTracking()
        updateHardwareKeyboardConnection()
        requestHardwareCursorUpdates()
        updateEnterKeyText(attribute)
    }

    /**
     * 宿主在拼音组合中重启输入（setText、改 inputType 等）时，框架已把编码定格成普通文字。
     * 仍是同一个输入框、且光标处的文字正好拼回 CyIME 刚写的编码时把它删掉；对不上就不碰任何文字。
     */
    private fun removeDetachedComposition(text: String, attribute: EditorInfo?, restarting: Boolean, sameField: Boolean) {
        val ic = currentInputConnection
        val selStart = attribute?.initialSelStart ?: -1
        val selEnd = attribute?.initialSelEnd ?: -1
        val window = text.length + 1
        fun before(): CharSequence? = (if (AndroidPlatform.initialSurroundingText) attribute?.getInitialTextBeforeCursor(window, 0) else null)
            ?: runCatching { ic?.getTextBeforeCursor(window, 0) }.getOrNull()
        fun after(): CharSequence? = (if (AndroidPlatform.initialSurroundingText) attribute?.getInitialTextAfterCursor(window, 0) else null)
            ?: runCatching { ic?.getTextAfterCursor(window, 0) }.getOrNull()
        val region = if (sameField && ic != null) locateDetachedComposition(text, selStart, selEnd, before(), after()) else null
        val removed = region != null && runCatching {
            ic!!.beginBatchEdit()
            try { ic.setComposingRegion(region.start, region.end) && ic.setComposingText("", 1) } finally { ic.endBatchEdit() }
        }.getOrDefault(false)
        // 只记长度与位置，不记文字内容。
        FileLogger.w("InputLifecycle", "inline composition detached: restarting=$restarting sameField=$sameField " +
            "len=${text.length} sel=$selStart/$selEnd located=${region != null} removed=$removed")
    }

    /**
     * 清理输入框中的 composing 区域（未上屏的拼音编码 / 语音临时文本）。
     *
     * 无论输入位置设置（输入框/候选栏）都执行。
     * 注意：composing 区域不存在时 [InputConnection.setComposingText] 并非空操作——
     * 它会在光标处"插入"空串，光标处有选中文字时等于删除整个选区
     * （收起键盘/焦点切换误删选中文字的根因）。因此仅在标记过 composing 时才清空，
     * 否则只调用 finishComposingText（无 composing 时是无害空操作，仅兜底清理残留 span）。
     */
    internal fun endComposingInputBox() {
        currentInputConnection?.let {
            if (inlineComposition.active) {
                it.setComposingText("", 0)
                it.finishComposingText()
            } else {
                it.finishComposingText()
            }
        }
        inlineComposition.ended()
    }

    internal fun expandHardwareCandidateBar() {
        hardwareCandidateExpandToken.intValue++
    }

    /**
     * 若当前存在未上屏的组词，先在正常打字态（isVoiceMode = false）下把第一候选提交上屏，
     * 原子替换掉输入框里的拼音组合区（绝不先置 isVoiceMode=true 导致 voiceTypingCommit 把编码和首选一起上屏），
     * 完成后再在主线程执行 [onReady] 正式开启语音会话与上下文基线采集。
     */
    internal fun runAfterCommittingFirstCandidate(onReady: () -> Unit) {
        val cand = candidateState.value
        val hasComposition = cand.isComposing || cand.inputText.isNotEmpty() || t9PartialSegments.isNotEmpty()
        if (!hasComposition) {
            endComposingInputBox()
            onReady()
            return
        }
        keyRouter.postRimeJob("voice_commit_first") {
            sessionController.commitFirstCandidateAndClearT9()
            withContext(Dispatchers.Main) {
                if (inlineComposition.active) endComposingInputBox()
                onReady()
            }
        }
    }

    /**
     * 当前输入框是否受限（密码/终端/NO_SUGGESTIONS，见 EditorInfoClassifier）：
     * 英文联想等补全类功能应短路。
     */
    internal fun isEditorRestricted(): Boolean = editorRestricted

    internal fun isSecretEditor(): Boolean = editorSecret

    /** 宿主输入框是终端（见 [TerminalEditor]）；键盘自己的输入框（剪贴板搜索等）不算。 */
    internal fun isTerminalEditor(): Boolean = TerminalEditor.active && !uiState.value.inputTarget.isInternal

    /** 终端不接系统粘贴菜单：直接上屏剪贴板文字。不是终端返回 false，由调用方照常交给宿主。 */
    internal fun pasteIntoTerminal(): Boolean {
        if (!isTerminalEditor()) return false
        val text = clipboardTextForPaste().orEmpty()
        if (text.isNotEmpty()) {
            dismissPredictionsForPaste()
            commitPastedText(text)
            hideClipboardSuggestionsAfterPaste()
        }
        return true
    }

    /**
     * 输入法自己读系统剪贴板里的文字，用来直接上屏（终端、不接粘贴或没粘上的输入框，见 [EditorPaste]）。
     * 输入法是默认输入法，系统允许它读；应用被单独关了剪贴板权限时这里照样读得到。没有文字（图片等）返回 null。
     */
    internal fun clipboardTextForPaste(): String? {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        return runCatching { clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this) }
            .getOrNull()?.toString()?.takeIf { it.isNotEmpty() }
    }

    /**
     * 当前宿主是否支持英文候选的"回删替换"机制。
     *
     * 英文直接上屏模式下，选中候选词需要 deleteSurroundingText 回删已上屏编码再提交候选词；
     * 终端等受限宿主对该能力（含文本探测接口）通常不支持，探针返回 null。
     * 此类宿主直接不提供英文联想候选。
     */
    private val englishEditorReadCapability = EditorReadCapability()

    internal fun shouldSkipPairedSymbols(): Boolean =
        EditorInfoClassifier.shouldSkipPairedSymbols(currentInputEditorInfo)

    internal fun supportsEnglishCandidateReplace(): Boolean {
        if (isSecretEditor()) return false
        if (uiState.value.inputTarget.isInternal) return true
        val ic = currentInputConnection ?: return false
        return englishEditorReadCapability.supports(uiState.value.inputSessionId, ic) {
            runCatching { ic.getTextBeforeCursor(1, 0) != null }.getOrDefault(false)
        }
    }

    override fun onDestroy() {
        destroying = true
        try {
            inputReadiness.close()
            inputStallWatchdog?.stop()
            runtimeObserver?.stop()
            stopVoicePillResume()
            predictionManager.invalidatePendingPredictions()
            mainHandler.removeCallbacksAndMessages(null)
            com.kingzcheung.xime.association.AssociationManager.flushLearning()
            predictionManager.flushEnglishLearning()
            serviceScope.cancel()
            imeSideInsetsHook.uninstall()
            runCatching { unregisterReceiver(screenStateReceiver) }
            if (EnterProbe.service?.get() === this) EnterProbe.service = null
            if (com.kingzcheung.xime.ui.keyboard.ImeHighRefresh.apply === highRefreshVote) {
                setHighRefresh(false)
                com.kingzcheung.xime.ui.keyboard.ImeHighRefresh.apply = null
            }
            if (rimeEngine.onSchemaSwitched === schemaSwitchPrefetch) rimeEngine.onSchemaSwitched = null
            KeyboardPanelLaunch.previewVisible = false
            if (com.kingzcheung.xime.ui.keyboard.HandwritingGlassRegion.reporter === handwritingGlassRegionReporter)
                com.kingzcheung.xime.ui.keyboard.HandwritingGlassRegion.reporter = null
            if (com.kingzcheung.xime.ui.keyboard.CursorLineMetrics.requester === cursorLineRequester)
                com.kingzcheung.xime.ui.keyboard.CursorLineMetrics.requester = null
            deferGlassBlurUntilHidden = false
            glassBlurWindows.values.forEach { it.dispose() }
            glassBlurWindows.clear()
            glassSurfaceBounds.clear()
            glassSurfaceOrigins.clear()
            hardwareInputManager.unregisterInputDeviceListener(hardwareInputListener)
            sharedPrefsListener?.let {
                SettingsPreferences.getPrefsPublic(this).unregisterOnSharedPreferenceChangeListener(it)
            }
            RimeEngine.setDeploymentCallback { _, _ -> }
            if (com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged === clipboardRelayStateListener) {
                com.kingzcheung.xime.clipboard.sync.ClipboardRelayChannel.onEnabledStateChanged = null
            }
            stopClipboardSync()
            if (::clipboardManager.isInitialized) {
                clipboardManager.release()
            }
            if (t9ControllerCreated) {
                t9Controller.close()
            }
            _viewModelStore.clear()
            feedbackManager.release()
            // The Rime engine is process-wide (the Application prepares it too). Keep it resident: the system
            // recreates this service when another keyboard was used in between, and destroying the engine here
            // made the next keyboard open reload every dictionary behind "正在加载词库".
            AssociationManager.release()
            voiceRecognitionHandler.release()
            com.kingzcheung.xime.handwriting.HandwritingEngine.release()
            ExtensionManager.release()
        } finally {
            mainHandler.removeCallbacksAndMessages(null)
            try {
                keyProcessingDispatcher.close()
            } finally {
                try {
                    super.onDestroy()
                } finally {
                    mainHandler.removeCallbacks(quietHiddenKeyboard)
                    if (!hiddenQuiet && lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                    }
                    if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
                        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
                    }
                }
            }
        }
    }
    
    internal fun hideKeyboard() {
        if (collapseScreenKeyboardToHardwareToolbar()) return
        // 连续语音开启时，点键盘收起按钮先记下续听再清理状态，再次打开键盘时自动续听。
        noteVoicePillInterrupted(VoiceSessionEnd.COLLAPSE_BUTTON)
        KeyboardPanelLaunch.closeTypingTrial?.invoke()
        clearInputState()
        requestHideSelf(0)
    }
    
    // 键盘被 App 收起时是否继续听写：按 voiceKeepsListeningAfter，现在一律结束（用户 11-02）。
    private var voiceKeptAlive = false
    /** 悬浮条是 App 收起键盘后自己弹出的：听写结束时一起收起。 */
    private var voicePillAuto = false
    /** 自己请求弹出悬浮条：这次显示请求不能当成用户点输入框而展开键盘。 */
    private var voicePillSelfShow = false
    /** 用户已经要求结束（返回键、输入框被清空）：随后的收起不能再续上听写。 */
    private var voiceStopRequested = false
    private var voiceFieldHadText = false
    /** 键盘主动执行清空/退格删正文后的短暂保护窗口，防止 onUpdateSelection 误判为「点发送」打断连续语音。 */
    private var voiceKeyboardDeletionUntilMs = 0L

    /** 键盘主动删空或退格删正文：保持语音听写不断麦，并冻结流式语音前缀防止旧话被吐回。 */
    internal fun noteKeyboardVoiceDeletion() {
        if (!uiState.value.isVoiceMode) return
        voiceFieldHadText = false
        voiceKeyboardDeletionUntilMs = android.os.SystemClock.uptimeMillis() + 800L
        voiceRecognitionHandler.onManualTextCommitted()
    }

    private fun stopVoiceBeforeLeaving() {
        voiceStopRequested = true
        // 发送/清空触发的自动停麦不清除连续语音续听标记（区别于用户主动点击停麦的 endVoiceSession）。
        voiceRecognitionHandler.cancelPreStart()
        voiceRecognitionHandler.finishRecognition()
    }

    /** 听写期间输入框被宿主发送清空：直接废弃旧句并立刻释放麦克风，避免迟到尾音回灌进已清空的输入框。 */
    private fun stopVoiceAfterFieldCleared() {
        pendingVoiceAutoSend = false
        voiceStopRequested = true
        voiceRecognitionHandler.endInputSession()
        restoreAfterVoiceFinish()
    }

    // ---- 开车连续语音（VoicePillResume，设置里默认关） ----
    /** 悬浮条是用户自己点收起变出来的；只有这种悬浮条才续听。 */
    private var voicePillByUser = false
    /** 悬浮条所在的应用：onStartInput 时 currentInputEditorInfo 已是新输入框，记号要记打断前的应用。 */
    private var voicePillPackage: String? = null
    private val voicePillResume by lazy { VoicePillResume(this) }
    /** 这个输入框符合续听：键盘弹出时直接显示悬浮条并开麦。 */
    private var voicePillResumePending = false
    /** 悬浮条听写因发送停下、焦点还在：收尾完接着听。 */
    private var voicePillRestartInPlace = false
    /** 这段听写是自动续上的：悬浮条写明，免得用户不知道麦克风为什么开着。 */
    private val voicePillAutoResumed = androidx.compose.runtime.mutableStateOf(false)

    /** 长按空格右锁触发的当次连续语音（不改持久化设置，主动停麦时清除）。 */
    private var temporaryVoiceContinuous = false
    /** 长按空格左侧普通锁触发的当次非连续语音（不论设置里的连续语音开关是否打开，均不触发连续语音）。 */
    private var suppressVoiceContinuousForSession = false

    /** 开始一次新语音会话时绑定当前应用包名并清零上轮遗留标志，避免包名粘滞在之前的应用上。 */
    internal fun beginVoiceSessionTracking() {
        voiceStopRequested = false
        voiceFieldHadText = false
        voiceKeyboardDeletionUntilMs = 0L
        voicePillPackage = currentInputEditorInfo?.packageName
        if (SettingsPreferences.isSttPillResume(this) && SettingsPreferences.isSttPillResumeUnlimited(this)) {
            SettingsPreferences.setSttPillResumePersistedArmed(this, true)
        }
    }

    internal fun resetVoiceContinuousSessionOverride() {
        suppressVoiceContinuousForSession = false
        if (!temporaryVoiceContinuous && uiState.value.spaceVoiceContinuousOverride != null) {
            uiState.value = uiState.value.copy(spaceVoiceContinuousOverride = null)
        }
    }

    internal fun beginSpaceVoiceHold() {
        suppressVoiceContinuousForSession = false
        temporaryVoiceContinuous = false
        if (uiState.value.voiceContinuousSession || uiState.value.spaceVoiceContinuousOverride != false) {
            uiState.value = uiState.value.copy(
                voiceContinuousSession = false,
                spaceVoiceContinuousOverride = false,
            )
        }
    }

    internal fun disableVoiceContinuousForSession() {
        suppressVoiceContinuousForSession = true
        temporaryVoiceContinuous = false
        if (uiState.value.voiceContinuousSession || uiState.value.spaceVoiceContinuousOverride != false) {
            uiState.value = uiState.value.copy(
                voiceContinuousSession = false,
                spaceVoiceContinuousOverride = false,
            )
        }
        voicePillResume.disarm()
        voicePillRestartInPlace = false
        voicePillResumePending = false
        cancelVoicePillResume()
    }

    internal fun enableTemporaryVoiceContinuous() {
        suppressVoiceContinuousForSession = false
        temporaryVoiceContinuous = true
        if (!uiState.value.voiceContinuousSession || uiState.value.spaceVoiceContinuousOverride != true) {
            uiState.value = uiState.value.copy(
                voiceContinuousSession = true,
                spaceVoiceContinuousOverride = true,
            )
        }
    }

    private fun voicePillResumeEnabled(): Boolean {
        if (suppressVoiceContinuousForSession) return false
        return SettingsPreferences.isSttPillResume(this) || temporaryVoiceContinuous
    }

    private fun voicePillResumeFieldAllowed(): Boolean {
        val audio = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
        val inCall = audio.mode == android.media.AudioManager.MODE_IN_CALL ||
            audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION
        return voicePillResumeFieldAllows(com.kingzcheung.xime.settings.IncognitoState.sensitiveEditor,
            editorInputPolicy.field.blocksVoice, inCall,
            com.kingzcheung.xime.util.PermissionHelper.hasRecordAudioPermission(this))
    }

    /** 排程续听前检查：除正常放行外，微信播完语音消息刚切出听筒的短暂通信态也允许先排程，真正开麦前再复查。 */
    private fun voicePillResumeFieldAllowedOrAudioSettling(): Boolean {
        val audio = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
        val sensitive = com.kingzcheung.xime.settings.IncognitoState.sensitiveEditor
        val blocksVoice = editorInputPolicy.field.blocksVoice
        val hasMic = com.kingzcheung.xime.util.PermissionHelper.hasRecordAudioPermission(this)
        val inCall = audio.mode == android.media.AudioManager.MODE_IN_CALL ||
            audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION
        if (voicePillResumeFieldAllows(sensitive, blocksVoice, inCall, hasMic)) return true
        return audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION &&
            voicePillShouldRetryForAudioMode(sensitive, blocksVoice, inCommunicationMode = true, hasMic, retriesUsed = 0)
    }

    /** 连续语音听写正被发送、失焦或换输入框打断：记下应用，回到展开键盘时自动续听。 */
    private fun noteVoicePillInterrupted(end: VoiceSessionEnd) {
        val state = uiState.value
        if (!state.isVoiceMode || !state.voiceSticky || voiceStopRequested) return
        val unlimited = SettingsPreferences.isSttPillResume(this) && SettingsPreferences.isSttPillResumeUnlimited(this)
        if (!unlimited && !(getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive) {
            stopVoicePillResume()
            return
        }
        if (voicePillResumeArmsAfter(end, pillByUser = true, enabled = voicePillResumeEnabled())) {
            val pkg = resolveVoicePillInterruptPackage(voicePillPackage, currentInputEditorInfo?.packageName)
            voicePillResume.arm(pkg)
        }
    }

    /** 用户自己停下：不再自动续听，同时复位当次临时连续/禁用连续语音。 */
    private fun stopVoicePillResume() {
        temporaryVoiceContinuous = false
        suppressVoiceContinuousForSession = false
        if (uiState.value.voiceContinuousSession || uiState.value.spaceVoiceContinuousOverride != null) {
            uiState.value = uiState.value.copy(
                voiceContinuousSession = false,
                spaceVoiceContinuousOverride = null,
            )
        }
        voicePillResume.disarm()
        voicePillPackage = null
        voicePillRestartInPlace = false
        voicePillResumePending = false
        cancelVoicePillResume()
    }

    /** 已排好、还没开麦的续听；这段时间里宿主再要求弹键盘不算用户要展开（见 onShowInputRequested）。 */
    private var voicePillResumeScheduled = false
    private var voicePillAudioRetryCount = 0

    private fun scheduleVoicePillResume(delayMs: Long = VOICE_PILL_RESUME_DELAY_MS, resetAudioRetries: Boolean = true) {
        if (resetAudioRetries) voicePillAudioRetryCount = 0
        mainHandler.removeCallbacks(resumeVoicePill)
        mainHandler.postDelayed(resumeVoicePill, delayMs)
        voicePillResumeScheduled = true
    }

    private fun cancelVoicePillResume() {
        mainHandler.removeCallbacks(resumeVoicePill)
        voicePillResumeScheduled = false
        voicePillAudioRetryCount = 0
    }

    /** 真正开麦前再查一遍：窗口在显示、有输入框焦点、这个框允许。 */
    private val resumeVoicePill = Runnable {
        voicePillResumeScheduled = false
        val state = uiState.value
        if (!isInputViewShown || currentInputConnection == null || state.isVoiceMode) return@Runnable
        if (!voicePillResumeEnabled() || !voicePillResume.appliesTo(currentInputEditorInfo?.packageName)) return@Runnable
        val audioMode = (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).mode
        val sensitive = com.kingzcheung.xime.settings.IncognitoState.sensitiveEditor
        val blocksVoice = editorInputPolicy.field.blocksVoice
        val hasMic = com.kingzcheung.xime.util.PermissionHelper.hasRecordAudioPermission(this)
        val inCall = audioMode == android.media.AudioManager.MODE_IN_CALL ||
            audioMode == android.media.AudioManager.MODE_IN_COMMUNICATION
        if (!voicePillResumeFieldAllows(sensitive, blocksVoice, inCall, hasMic)) {
            if (audioMode == android.media.AudioManager.MODE_IN_COMMUNICATION &&
                voicePillShouldRetryForAudioMode(sensitive, blocksVoice, inCommunicationMode = true, hasMic, voicePillAudioRetryCount)) {
                voicePillAudioRetryCount++
                scheduleVoicePillResume(delayMs = VOICE_PILL_AUDIO_MODE_RETRY_DELAY_MS, resetAudioRetries = false)
            }
            return@Runnable
        }
        voicePillAudioRetryCount = 0
        // 确认真正进入语音态后再消费续听记号，避免切窗瞬间回调未就绪导致记号白白丢失。
        keyboardCallbacks?.onVoiceStickyToggle?.invoke()
        if (uiState.value.isVoiceMode) {
            // 不限时长模式下保留磁盘持久标记（仅手动停麦清除），防止进程中途被系统杀掉丢失连续语音态。
            val keepPersistent = SettingsPreferences.isSttPillResume(this) && SettingsPreferences.isSttPillResumeUnlimited(this)
            voicePillResume.disarm(clearPersistent = !keepPersistent)
            voicePillAutoResumed.value = true
        }
    }

    private fun expandFromVoicePill() {
        if (!uiState.value.voiceCollapsed) return
        voicePillAuto = false
        // 展开键盘就是要自己打字：开车连续语音到此为止。
        voicePillByUser = false
        stopVoicePillResume()
        swapKeyboardContent {
            clearHardwareSurfaceBounds()
            uiState.value = uiState.value.copy(voiceCollapsed = false)
            applyWindowBackground()
        }
    }

    /** 语音悬浮条正在屏幕上（由悬浮条自己的组合进出维护），收起窗口前据此决定要不要先播退场。 */
    internal var voicePillOnScreen = false
    private var animatedHidePending = false

    /**
     * 整块输入法内容先淡出并下沉 [CONTENT_SHIFT_DP]，执行 [change]（换成键盘或悬浮条），再淡入上浮。
     * 时长沿用统一动效：退场 180ms、进场 200ms。
     */
    private fun swapKeyboardContent(change: () -> Unit) {
        if (!::keyboardContainer.isInitialized || !isInputViewShown) { change(); return }
        val shift = CONTENT_SHIFT_DP * resources.displayMetrics.density
        keyboardContainer.animate().cancel()
        keyboardContainer.animate().alpha(0f).translationY(shift)
            .setDuration(com.kingzcheung.xime.ui.theme.CyMotion.LONG_EXIT.toLong())
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction {
                change()
                keyboardContainer.animate().alpha(1f).translationY(0f)
                    .setDuration(com.kingzcheung.xime.ui.theme.CyMotion.MEDIUM.toLong())
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }.start()
    }

    /** 悬浮条在屏幕上时，窗口收起（点别处失焦、系统收起）先播退场再真正收起，不再一下子消失。 */
    override fun hideWindow() {
        if (!voicePillOnScreen || animatedHidePending || !::keyboardContainer.isInitialized || !isInputViewShown) {
            super.hideWindow(); return
        }
        animatedHidePending = true
        keyboardContainer.animate().cancel()
        keyboardContainer.animate().alpha(0f).translationY(CONTENT_SHIFT_DP * resources.displayMetrics.density)
            .setDuration(com.kingzcheung.xime.ui.theme.CyMotion.LONG_EXIT.toLong())
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction {
                animatedHidePending = false
                superHideWindow()
                keyboardContainer.alpha = 1f
                keyboardContainer.translationY = 0f
            }.start()
    }

    private fun superHideWindow() = super.hideWindow()

    override fun showWindow(showInput: Boolean) {
        // 退场动画中又要弹出：取消退场，内容恢复原样。
        if (animatedHidePending && ::keyboardContainer.isInitialized) {
            animatedHidePending = false
            keyboardContainer.animate().cancel()
            keyboardContainer.alpha = 1f
            keyboardContainer.translationY = 0f
        }
        super.showWindow(showInput)
    }

    private var compositionRefreshJob: kotlinx.coroutines.Job? = null

    /** Refresh requests never run JNI or plugin transforms on Main, nor fabricate an empty state on contention. */
    internal fun updateUI() {
        val admission = inputReadiness.ticket() ?: return
        serviceScope.launch(Dispatchers.Main.immediate) {
            if (!inputReadiness.accepts(admission)) return@launch
            compositionRefreshJob?.cancel()
            val session = uiState.value.inputSessionId
            compositionRefreshJob = launch(keyProcessingDispatcher) {
                val composition = rimeEngine.readQueuedComposition() ?: return@launch
                val transformed = if (composition.input.isNotEmpty()) candidateTransform.transform(
                    inputText = composition.input, preedit = composition.preedit,
                    engineCandidates = composition.candidates.toList(), asciiMode = composition.isAsciiMode,
                    firstPage = !composition.hasPrevPage,
                ) else null
                withContext(Dispatchers.Main) {
                    if (!inputReadiness.accepts(admission) || uiState.value.inputSessionId != session ||
                        !rimeEngine.isCandidateRevisionCurrent(composition.engineRevision)) return@withContext
                    if (transformed != null) sessionController.applyComposition(
                        composition.copy(candidates = transformed.candidates.toTypedArray()), transformed.actions,
                    ) else sessionController.applyComposition(composition)
                }
            }
        }
    }

    /**
     * 用户开始输入时清除候选栏中的 inline suggestions，让位于正常输入候选。
     */
    internal fun dismissInlineSuggestions() {
        inlineSuggestionManager?.clear()
    }


    

    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? {
        if (!AndroidPlatform.inlineSuggestions) return null
        if (inlineSuggestionManager == null) return null
        updateInlineSuggestionTheme()
        val result = inlineSuggestionManager.onCreateInlineSuggestionsRequest(uiExtras, currentInputEditorInfo?.packageName)
        return result
    }

    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        if (!AndroidPlatform.inlineSuggestions) return false
        return inlineSuggestionManager?.onInlineSuggestionsResponse(response) ?: false
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun updateInlineSuggestionTheme() {
        val state = uiState.value
        val isDark = when (state.darkMode) {
            1 -> true
            2 -> (resources.configuration.uiMode.and(
                android.content.res.Configuration.UI_MODE_NIGHT_MASK
            )) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            else -> false
        }
        val t = com.kingzcheung.xime.ui.theme.KeyboardThemes
        inlineSuggestionManager?.apply {
            val c = t.getCandidateTextColor(state.themeId, isDark)
            candidateTextColorArgb = (c.alpha * 255).toInt() shl 24 or
                (c.red * 255).toInt() shl 16 or
                (c.green * 255).toInt() shl 8 or
                (c.blue * 255).toInt()
            val label = c.copy(alpha = 0.6f)
            labelTextColorArgb = (label.alpha * 255).toInt() shl 24 or
                (label.red * 255).toInt() shl 16 or
                (label.green * 255).toInt() shl 8 or
                (label.blue * 255).toInt()
            isDarkTheme = isDark
        }
    }

    private var handwritingNormalInsetDp = 0
    private var handwritingOverlayActive = false

    /** 调节键盘期间报给应用的顶线停在进调节前（见 [ResizeInsetsFreeze]）。 */
    private val resizeInsetsFreeze = ResizeInsetsFreeze()

    /** 窄固定键盘报给系统的左右两边（见 [imeSideInsets]）；每次算避让时重算，其他模式都是 0。 */
    @Volatile private var imeSideInsetsWanted = ImeSideInsets.NONE
    private var imeInsetsComputeSeq = 0
    private val imeSideInsetsHook = ImeSideInsetsHook({ imeSideInsetsWanted }, { imeInsetsComputeSeq })

    override fun onComputeInsets(outInsets: Insets) {
        imeSideInsetsWanted = ImeSideInsets.NONE
        imeInsetsComputeSeq++
        computeImeInsets(outInsets)
        if (!uiState.value.showKeyboardResize)
            resizeInsetsFreeze.noteReported(outInsets.contentTopInsets, outInsets.visibleTopInsets)
    }

    private fun computeImeInsets(outInsets: Insets) {
        val state = uiState.value
        if ((state.handwritingExpanded || handwritingOverlayActive) &&
            (keyboardViewModel.page.value.underlyingPage() as? KeyboardPage.Main)?.type == com.kingzcheung.xime.keyboard.MainType.HANDWRITING) {
            val windowHeight = window.window?.decorView?.height ?: resources.displayMetrics.heightPixels
            val reserve = if (state.isFloatingMode) 0 else (handwritingNormalInsetDp * resources.displayMetrics.density).roundToInt()
            // 固定键盘全屏时应用只让出底下那块按键（候选栏 + 展开栏 + 底排）：以前一直让出平时手写键盘的整高，
            // 输入框和底下按键之间空出一大截透明书写区（11-25 用户：全屏手写高度不对）。
            val footerTop = handwritingGlassControls?.top?.takeIf { !state.isFloatingMode && state.handwritingExpanded }
            outInsets.contentTopInsets = (footerTop?.coerceIn(windowHeight - reserve, windowHeight) ?: (windowHeight - reserve))
                .coerceAtLeast(0)
            outInsets.visibleTopInsets = outInsets.contentTopInsets
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
            return
        }
        if (state.showKeyboardResize) {
            // 调节层是全屏交互画布，但不能把宿主 App 顶到只剩一条缝。整个 IME 窗口可触摸。
            // 报给应用的顶线停在进调节前（11-23 红米 Android 12：报成「键盘没了」，应用把输入法收起了）；
            // 设置页预览照旧报成不占地方，设置页自己的排版不动。
            val screenBottom = resources.displayMetrics.heightPixels
            val (contentTop, visibleTop) = if (settingsPreviewEditor) screenBottom to screenBottom
                else resizeInsetsFreeze.duringResize(screenBottom)
            outInsets.contentTopInsets = contentTop
            outInsets.visibleTopInsets = visibleTop
            if (settingsPreviewEditor) {
                // 设置页的返回、收起和说明区域属于 Activity，键盘只接收自己边框及把手上的操作。
                outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
                val bounds = settingsResizeBounds
                if (bounds != null) outInsets.touchableRegion.set(bounds) else outInsets.touchableRegion.setEmpty()
            } else outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
            return
        }
        if (state.isCompact || state.voiceCollapsed) {
            val height = window.window?.decorView?.height ?: resources.displayMetrics.heightPixels
            if (state.isCompact) {
                // 物理键盘浮条纯悬浮：不占底部空间，应用不会因为它把输入框抬高；挡到内容时由用户拖动浮条。
                outInsets.contentTopInsets = height
                outInsets.visibleTopInsets = height
            } else {
                // 语音悬浮条靠边的竖条不占 App 底部；拖动和归位期间留空不变，免得 App 每帧跟着上下跳。
                val liveReserve = hardwareToolbarBounds.value?.takeIf {
                    !(it.height() > it.width()) &&
                        (hardwareToolbarPosition.value.yFraction >= 1f ||
                            height - it.bottom <= (24 * resources.displayMetrics.density).roundToInt())
                }?.top ?: height
                val bottomReserve = if (voicePillMoving) voicePillReserveTop ?: liveReserve
                    else liveReserve.also { voicePillReserveTop = it }
                outInsets.contentTopInsets = bottomReserve.coerceIn(0, height)
                outInsets.visibleTopInsets = bottomReserve.coerceIn(0, height)
            }
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.setEmpty()
            // Union visible surfaces, never their bounding rectangle: the transparent
            // area between the toolbar and caret must keep passing touches to the app.
            hardwareToolbarBounds.value?.let { outInsets.touchableRegion.op(it, android.graphics.Region.Op.UNION) }
            hardwarePreeditBounds?.let { outInsets.touchableRegion.op(it, android.graphics.Region.Op.UNION) }
            hardwareCandidateBounds?.let { outInsets.touchableRegion.op(it, android.graphics.Region.Op.UNION) }
            hardwarePopoverBounds?.let { outInsets.touchableRegion.op(it, android.graphics.Region.Op.UNION) }
            hardwareVoicePillBounds?.let { outInsets.touchableRegion.op(it, android.graphics.Region.Op.UNION) }
            return
        } else if (isFloatingVoicePadActive(state)) {
            outInsets.apply {
                contentTopInsets = resources.displayMetrics.heightPixels
                visibleTopInsets = resources.displayMetrics.heightPixels
                touchableInsets = Insets.TOUCHABLE_INSETS_REGION
                touchableRegion.setEmpty()
                floatingVoicePadTouchRegions.forEach {
                    touchableRegion.op(it, android.graphics.Region.Op.UNION)
                }
            }
        } else if (state.isFloatingMode) {
            outInsets.apply {
                contentTopInsets = resources.displayMetrics.heightPixels
                visibleTopInsets = resources.displayMetrics.heightPixels
                touchableInsets = Insets.TOUCHABLE_INSETS_REGION
                val decor = window.window?.decorView ?: return
                if (currentEffectiveKeyboardHeight <= 0) {
                    val isLandscape = resources.configuration.screenWidthDp > resources.configuration.screenHeightDp
                    val kbH = KeyboardHeightProfiles.floating(
                        this@XimeInputMethodService, isLandscape,
                        ((resources.displayMetrics.heightPixels / resources.displayMetrics.density).roundToInt() -
                            tryGetStatusBarHeightDp(this@XimeInputMethodService, window.window)).coerceAtLeast(1),
                    )
                    currentEffectiveKeyboardHeight = kbH + resources.configuration.floatingFooterHeightDp
                }
                val density = resources.displayMetrics.density
                val hostLocation = IntArray(2)
                if (::keyboardContainer.isInitialized) keyboardContainer.getLocationInWindow(hostLocation)
                val hostWidth = if (::keyboardContainer.isInitialized && keyboardContainer.width > 0)
                    keyboardContainer.width else decor.width
                val hostHeight = if (::keyboardContainer.isInitialized && keyboardContainer.height > 0)
                    keyboardContainer.height else decor.height
                // 卡片已测量到就直接用它；只有还没测到时才去算一次兜底尺寸（resolveKeyboardSize 不便宜）。
                val measuredCard = floatingCardBounds
                if (measuredCard != null) {
                    if (com.kingzcheung.xime.ui.keyboard.isFloatingRotated(state.floatingRotation)) {
                        // 卡片按当前角度转过去，用十几条横条近似；只在卡片或角度变了才重算。
                        touchableRegion.set(rotatedTouchRegion(measuredCard, state.floatingRotation))
                    } else touchableRegion.set(measuredCard)
                } else {
                    val minimumBottom = maxOf(
                        tryGetVisibleNavBarHeightDp(this@XimeInputMethodService, window.window) * density,
                        bottomInsetPxState.value.toFloat(),
                    )
                    val fallbackSize = resolveKeyboardSize((hostWidth / density).roundToInt(),
                        (hostHeight / density).roundToInt(), kotlin.math.ceil(minimumBottom / density).toInt(), state)
                    val fallback = com.kingzcheung.xime.ui.keyboard.floatingCardRect(
                        hostWidth.toFloat(), hostHeight.toFloat(), fallbackSize.width * density,
                        (if (currentFloatingCardHeightDp > 0) currentEffectiveKeyboardHeight
                            else fallbackSize.height + resources.configuration.floatingFooterHeightDp) * density,
                        state.floatingOffsetX * density, state.floatingOffsetY * density, minimumBottom,
                    )
                    touchableRegion.set(
                        hostLocation[0] + fallback.left.roundToInt(),
                        hostLocation[1] + fallback.top.roundToInt(),
                        hostLocation[0] + fallback.right.roundToInt(),
                        hostLocation[1] + fallback.bottom.roundToInt(),
                    )
                }
                floatingCardBounds?.takeUnless { com.kingzcheung.xime.ui.keyboard.isFloatingRotated(state.floatingRotation) }
                    ?.let { card -> splitKeyboardGap.hole(card.bottom.toFloat()) }?.let {
                    touchableRegion.op(it.left.roundToInt(), it.top.roundToInt(),
                        it.right.roundToInt(), it.bottom.roundToInt(), android.graphics.Region.Op.DIFFERENCE)
                }
                // 锁定按钮、亮着的四角把手以及主窗口编码条各自收触摸，中间的空白仍交给底下的应用。
                floatingCornerHandleBounds.forEach { touchableRegion.op(it, android.graphics.Region.Op.UNION) }
                dockedPreeditOverlayHost.touchBounds?.let { touchableRegion.op(it, android.graphics.Region.Op.UNION) }
            }
        } else {
            // 非浮动模式：窗口全屏，容器物理高度 = Compose 内容总高（含底部留白），
            // 容器在窗口内底部对齐（gravity BOTTOM）。
            // contentTopInsets 直接用容器顶部在窗口中的 y 同步计算：
            // 容器高度变化（面板撑高/收起）→ View relayout → traversal → 本方法
            // 自动以新几何重算并上报，无需 hack；窗口全屏时 super 会误判键盘占满
            // 全屏导致布局下沉，故必须显式报告容器顶部。
            if (::keyboardContainer.isInitialized && keyboardContainer.height > 0) {
                val loc = IntArray(2)
                keyboardContainer.getLocationInWindow(loc)
                val targetHeight = keyboardContainer.layoutParams.height
                val topPx = if (targetHeight > 0 && targetHeight != keyboardContainer.height) {
                    ((window.window?.decorView?.height ?: resources.displayMetrics.heightPixels) - targetHeight).coerceAtLeast(0)
                } else loc[1].coerceAtLeast(0)
                val overhangPx = (activeStickerOverhangDp * resources.displayMetrics.density).roundToInt().coerceAtLeast(0)
                val keyboardTopPx = (topPx + overhangPx).coerceAtLeast(0)
                val card = fixedCardBounds
                // 键盘比窗口窄、输入框整个在卡片左边或右边（如旁边的小窗）：没盖住它，跟悬浮键盘一样报「不占地方」，
                // 小窗和应用都留在原处。系统只收一条顶线、不收左右范围，报了顶线就会把整屏宽度都当成被盖住。
                val editor = softEditorBoundsOnScreen
                val editorBeside = card != null && editor != null && !hasHardwareKeyboard && run {
                    val decorOnScreen = IntArray(2)
                    window.window?.decorView?.getLocationOnScreen(decorOnScreen)
                    narrowKeyboardLeavesEditorUncovered(card.left, card.right, keyboardContainer.width,
                        SettingsPreferences.isKeyboardBlankFilled(this),
                        editor.left - decorOnScreen[0], editor.right - decorOnScreen[0])
                }
                val settledTopPx = if (clipboardMotionActive) (clipboardFrozenInsetsTopPx ?: keyboardTopPx)
                    else keyboardTopPx.also { clipboardFrozenInsetsTopPx = it }
                val reportedTop = if (editorBeside)
                    window.window?.decorView?.height ?: resources.displayMetrics.heightPixels else settledTopPx
                outInsets.contentTopInsets = reportedTop
                outInsets.visibleTopInsets = reportedTop
                // Transparent side gutters and top sticker overhang band must not swallow touches to the host app.
                val splitHole = card?.let { splitKeyboardGap.hole(it.bottom.toFloat()) }
                val containerBottom = loc[1] + keyboardContainer.height
                val preeditTouch = dockedPreeditOverlayHost.touchBounds
                if (overhangPx > 0 || preeditTouch != null || (card != null && (card.width() < keyboardContainer.width || splitHole != null))) {
                    // 透明和触摸范围不改变固定键盘的避让高度。宿主底部操作栏也必须
                    // 避让整张卡片（包含工具栏/候选栏），不能仅依赖编辑框的自动平移。
                    outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
                    val touchBottom = card?.bottom ?: containerBottom
                    val wholeWidth = card == null || card.width() >= keyboardContainer.width || SettingsPreferences.isKeyboardBlankFilled(this)
                    if (card != null && com.kingzcheung.xime.platform.AndroidPlatform.windowInsetTypes) {
                        imeSideInsetsWanted = imeSideInsets(
                            window.window?.decorView?.width ?: 0,
                            card.left,
                            card.right,
                            wholeWidth,
                        )
                    }
                    // 「填满留空处」或满宽卡片时整宽收触摸；否则按卡片左右收触摸；顶部统一从 keyboardTopPx 开始，超界贴纸带与编码带空白完全穿透。
                    if (wholeWidth) {
                        outInsets.touchableRegion.set(loc[0], keyboardTopPx, loc[0] + keyboardContainer.width, touchBottom)
                    } else {
                        outInsets.touchableRegion.set(card.left, keyboardTopPx, card.right, touchBottom)
                    }
                    // 分体中缝不拦截触摸，点到的是下面的应用。
                    splitHole?.let {
                        outInsets.touchableRegion.op(it.left.roundToInt(), it.top.roundToInt(),
                            it.right.roundToInt(), it.bottom.roundToInt(), android.graphics.Region.Op.DIFFERENCE)
                    }
                    preeditTouch?.let { outInsets.touchableRegion.op(it, android.graphics.Region.Op.UNION) }
                } else {
                    outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_VISIBLE
                }
            } else {
                super.onComputeInsets(outInsets)
            }
        }
    }

    /** 插件下行事件投递器（input_changed / text_committed，敏感输入豁免）。 */
    internal val pluginEvents = PluginEventDispatcher(this)

    /** 候选词变换协调器（插件 candidate_transform 能力，hotPath：key-processing 线程同步调用）。 */
    internal val candidateTransform = CandidateTransformCoordinator(this)

    override fun commitText(text: String) {
        commitTextAndPredict(text, isPaste = false)
    }

    /**
     * 粘贴性质上屏：保留文本提交事件并带 is_paste 标记，但不触发打字联想。
     * text_committed 事件语义是"文本上屏"
     * （照常投递给所有订阅插件），是否把粘贴计入打字量由插件自行决定
     * （typing-stats 过滤，用户反馈"一天一万多字"的主要来源即长文本粘贴）。
     */
    internal fun commitPastedText(text: String) {
        commitTextAndPredict(text, isPaste = true)
    }

    internal fun dismissPredictionsForPaste() {
        predictionManager.invalidatePendingPredictions()
        candidateState.value = candidateState.value.copy(
            associationCandidates = emptyList(), pendingEnglishText = "", favoriteMatches = emptyList(),
        )
    }

    /**
     * 用系统剪贴板粘贴过（屏幕 Ctrl+V、编辑面板或手势的粘贴、实体键盘 Ctrl+V）：候选栏的剪贴板胶囊收起，
     * 粘贴的那条记作用过，回到这个输入框也不再出现，和点胶囊上屏一样（用户 11-08：粘贴后上面仍显示复制的内容）。
     * 30 秒内还复制过别的、没粘的那几条照旧留在候选栏。只在主线程调用。
     */
    internal fun hideClipboardSuggestionsAfterPaste() {
        val state = candidateState.value
        if (!state.isShowingRecentClipboard) return
        if (::clipboardManager.isInitialized) {
            val pasted = runCatching { clipboardManager.getCurrentClipboardText() }.getOrNull()
            when {
                !pasted.isNullOrEmpty() -> clipboardManager.markConsumed(pasted)
                // 剪贴板里是图片（胶囊只在图片比文字新时显示它）：粘的就是这张，下次弹出不再预览。
                state.clipboardImage != null -> clipboardManager.images.dismissPreview(state.clipboardImage.uri)
            }
        }
        candidateState.value = state.copy(
            candidates = emptyList(),
            candidateComments = emptyList(),
            clipboardImage = null,
            clipboardExtractedCount = 0,
            clipboardDualItems = false,
            isShowingRecentClipboard = false,
        )
    }

    internal fun submitText(text: String, caret: CommitCaret = CommitCaret.NONE): TextCommitResult {
        InputCommandOwner.requireOwner().requireCurrent(inputReadiness, uiState.value.inputSessionId)
        return commitTextAndPredict(text, false, caret = caret)
    }

    /**
     * 通讯录的人名、号码：按敏感文字上屏（不发 text_committed、不进打字统计、不记联想），
     * 清掉联想上下文，这次和下一次上屏之间不配对学习，上屏后也不出联想。
     */
    internal fun submitPrivateText(text: String, caret: CommitCaret = CommitCaret.NONE): TextCommitResult {
        InputCommandOwner.requireOwner().requireCurrent(inputReadiness, uiState.value.inputSessionId)
        val result = commitTextSilently(text, isSensitive = true, caret = caret)
        if (result.accepted) {
            predictionManager.invalidatePendingPredictions()
            predictionManager.clearCommittedText()
            candidateState.value = candidateState.value.copy(associationCandidates = emptyList())
        }
        return result
    }

    /** [chained]: [text] 是选中的联想词，接着出的联想要够有把握才出（[continuesAssociationChain]）。 */
    internal fun commitTextAndPredict(text: String, isPaste: Boolean, allowPrediction: Boolean = true,
        caret: CommitCaret = CommitCaret.NONE, chained: Boolean = false): TextCommitResult {
        // Invalidate before delivery: a queued prediction or English completion must
        // not reappear after a paste, including rejected/internal-editor pastes.
        if (isPaste) dismissPredictionsForPaste()
        val result = commitTextSilently(text, isPaste, caret = caret)
        if (result == TextCommitResult.ACCEPTED_HOST) {
            if (isPaste || isSecretEditor() || editorInputPolicy.directInput) {
                if (candidateState.value.favoriteMatches.isNotEmpty()) {
                    candidateState.value = candidateState.value.copy(favoriteMatches = emptyList())
                }
            } else {
                updateFavoriteMatchesAfterCommit(text)
            }
        }
        if (result != TextCommitResult.ACCEPTED_HOST || isPaste || !allowPrediction) return result
        if (isSecretEditor() || editorInputPolicy.directInput) return result
        if (!canPredictAfter(text)) {
            predictionManager.invalidatePendingPredictions()
            candidateState.value = candidateState.value.copy(associationCandidates = emptyList(), pendingEnglishText = "")
            return result
        }
        if (isChineseMode) {
            val predictionAdmission = inputReadiness.ticket()
            val predictionEditor = uiState.value.inputSessionId
            val predictionRevision = predictionManager.reservePrediction()
            mainHandler.post {
                if (predictionAdmission != null && inputReadiness.accepts(predictionAdmission) &&
                    uiState.value.inputSessionId == predictionEditor && !uiState.value.isAsciiMode &&
                    predictionManager.requestRevision == predictionRevision) {
                    getPredictionFromPlugin(predictionManager.lastCommittedText, endsWithWholeWord(text), chained)
                }
                predictionManager.releasePrediction(predictionRevision)
            }
        }
        return result
    }

    private var lastObservedInputTarget: InputTarget = InputTarget.Host
    private var lastObservedInternalEditor: java.lang.ref.WeakReference<android.widget.EditText>? = null
    @Volatile internal var inputTargetGeneration: Long = 0L
        private set

    /**
     * 追踪同一宿主会话内内部输入框目标（或挂载实例）的切换代际。
     * 主线程调用，保证快速切换快捷发送正文/编码/工具面板/搜索框时，旧目标的排队按键不会串写到新目标。
     */
    internal fun syncInputTargetGeneration(): Long {
        val current = uiState.value.inputTarget
        val currentEditor = current.editText()
        val previousEditor = lastObservedInternalEditor?.get()
        if (current != lastObservedInputTarget ||
            (current.isInternal && currentEditor != null && previousEditor != null && currentEditor !== previousEditor)
        ) {
            lastObservedInputTarget = current
            lastObservedInternalEditor = currentEditor?.let { java.lang.ref.WeakReference(it) }
            inputTargetGeneration++
        } else if (current.isInternal && currentEditor != null && previousEditor == null) {
            lastObservedInternalEditor = java.lang.ref.WeakReference(currentEditor)
        } else if (!current.isInternal) {
            lastObservedInternalEditor = null
        }
        return inputTargetGeneration
    }

    internal fun captureEditorTargetSnapshot(): EditorTargetSnapshot {
        val generation = syncInputTargetGeneration()
        val state = uiState.value
        val target = state.inputTarget
        return EditorTargetSnapshot(
            sessionId = state.inputSessionId,
            target = target,
            targetGeneration = generation,
            editText = target.editText(),
            toolPanelEpoch = if (target === InputTarget.ToolPanel) state.toolPanelRequestEpoch else 0L,
        )
    }

    internal fun isEditorTargetCurrent(snapshot: EditorTargetSnapshot): Boolean {
        val generation = syncInputTargetGeneration()
        return snapshot.matches(uiState.value, generation)
    }

    /**
     * 键盘自有内部输入框（新增固定正文/编码、英文词编辑、剪贴板搜索、工具面板）统一退格：
     * 有选区删选区，无选区时先支持成对空符号双删，否则删光标前一个完整字素簇。
     * 需在主线程调用；若当前目标不是内部输入框返回 false；若内部输入框尚未挂载也返回 true（绝不回退到宿主输入框）。
     */
    internal fun deleteInInternalEditor(target: InputTarget = uiState.value.inputTarget): Boolean {
        if (!target.isInternal) return false
        val box = target.editText() ?: return true
        if (target.usesToolPanelField && box === ToolPanelEditTextHolder.editText) {
            ToolPanelEditTextHolder.clearInlineComposing(box)
        }
        if (box.selectionStart == box.selectionEnd && uiState.value.inputTarget.editText() === box &&
            SettingsPreferences.isPairedSymbolsEnabled(this) && deleteEmptyPairAroundCursor()) {
            return true
        }
        target.deleteSelectionOrCharInEditor(box)
        return true
    }

    /**
     * 静默上屏：与 [commitText] 相同的落盘路径（内部编辑器重定向、InputConnection、
     * text_committed 事件、联想上下文/输入统计），但不触发联想推理。
     * 手写叠写自动上屏/替换使用——笔画替换频率高，逐次推理既浪费又会闪烁候选栏。
     * [isPaste] 标记粘贴性质上屏，透传到 text_committed payload（见 commitPastedText）。
     * 需在主线程调用。
     */
    /** 刚经智能标点转为半角的单个符号；下一次上屏若以汉字开头，则自动回改为全角。 */
    @Volatile
    internal var pendingSmartPunctuation: SmartPunctuation.PendingRevert? = null

    /** 待回改智能标点落盘后的宿主光标位置；后续光标离开该位置时立即作废。 */
    @Volatile
    internal var pendingSmartPunctuationCaret: Int? = null

    /** 最近一次被智能标点转成半角的原始标点（如「。」或「（」），供紧接着按删除后重输同标点时跳过转换。 */
    @Volatile
    internal var lastSmartPunctuationLiteral: String? = null

    /** 刚删除了智能标点转换出的半角符号后，若下一次立刻输入同一个原始标点，则跳过智能转换原样输出。 */
    @Volatile
    internal var skipSmartPunctuationLiteral: String? = null

    internal fun clearSmartPunctuationState() {
        pendingSmartPunctuation = null
        pendingSmartPunctuationCaret = null
        lastSmartPunctuationLiteral = null
        skipSmartPunctuationLiteral = null
    }

    /**
     * 语音识别即将首次向宿主输入框写字前调用：若刚经智能标点转为半角（如 `bug,`），
     * 且语音内容以汉字开头，则把该半角标点原地回改为全角（`bug，`），与键盘打中文保持一致。
     */
    internal fun consumeSmartPunctuationBeforeVoiceWrite(ic: InputConnection, text: String): Pair<String, String>? {
        if (text.isEmpty() || voiceTarget.internal) return null
        val revertPunct = pendingSmartPunctuation ?: return null
        // 宿主存在主动选区时绝不执行回改，避免 commitText 误删用户刚框选的正文。
        val selected = runCatching { ic.getSelectedText(0) }.getOrNull()
        if (!selected.isNullOrEmpty()) return null
        pendingSmartPunctuation = null
        pendingSmartPunctuationCaret = null
        lastSmartPunctuationLiteral = null
        skipSmartPunctuationLiteral = null
        if (!SmartPunctuation.startsWithHan(text)) return null
        val before = runCatching { ic.getTextBeforeCursor(revertPunct.half.length, 0)?.toString() }.getOrNull()
        if (before != revertPunct.half) return null
        ic.beginBatchEdit()
        val reverted = try {
            if (ic.deleteSurroundingText(revertPunct.half.length, 0)) {
                val ok = ic.commitText(withTextLocale(revertPunct.full), 1)
                if (!ok) {
                    // 全角写入失败时立即补回原半角标点，绝不让标点凭空丢失。
                    ic.commitText(revertPunct.half, 1)
                }
                ok
            } else {
                false
            }
        } finally {
            ic.endBatchEdit()
        }
        return if (reverted) revertPunct.half to revertPunct.full else null
    }

    internal fun commitTextSilently(text: String, isPaste: Boolean = false, isSensitive: Boolean = false,
        caret: CommitCaret = CommitCaret.NONE): TextCommitResult {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Editor commits belong to Main" }
        if (InputCommandOwner.current.get() == null) {
            check(com.kingzcheung.xime.rime.RimeCommandContext.validity.get() == null) {
                "Queued editor delivery lost its command owner"
            }
            // Explicit boundary for synchronous Main callbacks (clipboard/handwriting/voice).
            // Queued keyboard commands use submitText(), which requires an existing owner.
            val admission = inputReadiness.ticket() ?: return TextCommitResult.NO_CONNECTION
            val editor = uiState.value.inputSessionId
            val owner = InputCommandOwner(admission, editor) {
                if (!inputReadiness.accepts(admission) || uiState.value.inputSessionId != editor)
                    throw kotlinx.coroutines.CancellationException("Expired direct editor action")
            }
            return owner.runInline { commitTextSilently(text, isPaste, isSensitive, caret) }
        }
        val owner = InputCommandOwner.requireOwner()
        owner.requireCurrent(inputReadiness, uiState.value.inputSessionId)
        val snapshot = owner.targetSnapshot
        if (snapshot != null && !isEditorTargetCurrent(snapshot)) return TextCommitResult.REJECTED
        // 「我的短语」的换行在短语表里是 U+2028，上屏换回换行；粘贴的原文不动。
        val delivered = if (isPaste) text else com.kingzcheung.xime.settings.PhraseLineBreaks.typed(text)
        val target = uiState.value.inputTarget
        if (target.isInternal) {
            val editor = target.editText() ?: return TextCommitResult.NO_CONNECTION
            if (editor === ToolPanelEditTextHolder.editText) {
                ToolPanelEditTextHolder.clearInlineComposing(editor)
            }
            val editable = editor.text ?: return TextCommitResult.NO_CONNECTION
            val rawStart = editor.selectionStart.coerceIn(0, editable.length)
            val rawEnd = editor.selectionEnd.coerceIn(0, editable.length)
            val start = minOf(rawStart, rawEnd)
            var end = maxOf(rawStart, rawEnd)
            val styledDelivered = if (isPaste) delivered else withTextLocale(delivered)
            when {
                caret.symmetricQuote && delivered.endsWith("\"") -> {
                    val prefix = delivered.dropLast(1)
                    val selected = if (prefix.isEmpty() && end > start) editable.subSequence(start, end) else null
                    val beforeText = editable.subSequence((start - 64).coerceAtLeast(0), start).toString() + prefix
                    val afterText = if (end < editable.length) editable.subSequence(end, (end + 1).coerceAtMost(editable.length)) else null
                    when (PairedSymbols.resolveSymmetricQuoteAction(selected, beforeText, afterText)) {
                        PairedSymbols.SymmetricQuoteAction.WRAP -> {
                            val wrapped = "\"${selected?.toString().orEmpty()}\""
                            editable.replace(start, end, wrapped)
                            editor.setSelection(start + wrapped.length)
                        }
                        PairedSymbols.SymmetricQuoteAction.OVERTYPE -> {
                            if (prefix.isEmpty() && start == end && end < editable.length && editable[end] == '"') end++
                            editable.replace(start, end, styledDelivered)
                            editor.setSelection(start + delivered.length)
                        }
                        PairedSymbols.SymmetricQuoteAction.SINGLE -> {
                            editable.replace(start, end, styledDelivered)
                            editor.setSelection(start + delivered.length)
                        }
                        PairedSymbols.SymmetricQuoteAction.PAIR -> {
                            val pairText = "$delivered\""
                            editable.replace(start, end, pairText)
                            editor.setSelection(start + delivered.length)
                        }
                    }
                }
                caret.caretBack > 0 && caret.pairOpenLength > 0 &&
                    delivered.length == caret.pairOpenLength + caret.caretBack &&
                    end > start && (end - start) <= PairedSymbols.MAX_WRAP_SELECTION_LENGTH -> {
                    val selected = editable.subSequence(start, end).toString()
                    val open = delivered.dropLast(caret.caretBack)
                    val close = delivered.takeLast(caret.caretBack)
                    val wrapped = open + selected + close
                    editable.replace(start, end, wrapped)
                    editor.setSelection(start + wrapped.length)
                }
                else -> {
                    val overtype = caret.overtype
                    if (overtype != null && start == end && editable.startsWith(overtype, end)) end += overtype.length
                    editable.replace(start, end, styledDelivered)
                    val back = if (caret.wrapOnly) 0 else caret.caretBack.coerceIn(0, delivered.length)
                    editor.setSelection(start + delivered.length - back)
                }
            }
            return TextCommitResult.ACCEPTED_INTERNAL
        }
        val connection = currentInputConnection ?: return TextCommitResult.NO_CONNECTION
        if (caret == CommitCaret.NONE || caret.wrapOnly) PairedSymbols.invalidatePendingCaretCheck()
        val revertPunct = pendingSmartPunctuation.also {
            pendingSmartPunctuation = null
            pendingSmartPunctuationCaret = null
        }
        lastSmartPunctuationLiteral = null
        skipSmartPunctuationLiteral = null
        val voiceTypingCommit = uiState.value.isVoiceMode && !isTerminalEditor()
        val committed = if (voiceTypingCommit) {
            // 语音开启时保留用户当前光标位置（支持在句中移动光标手动改字/补字），
            // 先结束可能残留的语音组合区避免覆盖整段语音，再在当前光标处写入并通知语音冻结旧前缀。
            connection.beginBatchEdit()
            try {
                connection.finishComposingText()
                when {
                    caret != CommitCaret.NONE -> connection.commitTextWithCaret(delivered, caret)
                    // 多行短语一行一行上屏（见 commitPhraseLines）。
                    com.kingzcheung.xime.settings.PhraseLineBreaks.STORED in text && !isPaste -> connection.commitPhraseLines(delivered)
                    else -> connection.commitText(if (isPaste) delivered else withTextLocale(delivered), 1)
                }
            } finally {
                connection.endBatchEdit()
            }
        } else if (revertPunct != null && !isPaste && caret == CommitCaret.NONE &&
            com.kingzcheung.xime.settings.PhraseLineBreaks.STORED !in text &&
            SmartPunctuation.startsWithHan(delivered)) {
            // 智能标点后悔回改：英文/数字后的半角标点若紧接着上屏汉字，则原地回改为全角。
            connection.beginBatchEdit()
            try {
                if (inlineComposition.active) {
                    connection.setComposingText("", 1)
                    connection.finishComposingText()
                }
                val before = runCatching { connection.getTextBeforeCursor(revertPunct.half.length, 0)?.toString() }.getOrNull()
                if (before == revertPunct.half && connection.deleteSurroundingText(revertPunct.half.length, 0)) {
                    connection.commitText(withTextLocale(revertPunct.full + delivered), 1)
                } else {
                    connection.commitText(withTextLocale(delivered), 1)
                }
            } finally {
                connection.endBatchEdit()
            }
        } else {
            when {
                caret != CommitCaret.NONE -> connection.commitTextWithCaret(delivered, caret)
                // 多行短语一行一行上屏（见 commitPhraseLines）。
                com.kingzcheung.xime.settings.PhraseLineBreaks.STORED in text && !isPaste -> connection.commitPhraseLines(delivered)
                else -> connection.commitText(if (isPaste) delivered else withTextLocale(delivered), 1)
            }
        }
        if (!committed) return TextCommitResult.REJECTED
        if (voiceTypingCommit) voiceRecognitionHandler.onManualTextCommitted()
        if (inlineComposition.text != null) inlineComposition.ended()
        if (isSensitive || isSecretEditor()) return TextCommitResult.ACCEPTED_HOST
        pluginEvents.onTextCommitted(delivered, isPaste)
        typingStatsSource().let { source ->
            com.kingzcheung.xime.stats.TypingStats.onCommit(delivered, isPaste, source, softKeyboard = !hasHardwareKeyboard,
                combo = typingStatsCombo(source, !hasHardwareKeyboard))
        }
        // 英文记忆（11-25 他：英文直出、九键、14 键里打的 Abc123 也要记住）：一个不是字母的字上屏后看它前面的词，
        // 带数字或中间有大写的记进 cyime_en_memory.txt，雾凇 26 键、英文单词方案里打开头就补全。
        if (!isPaste && delivered.length == 1 && !delivered[0].isLetter() && !com.kingzcheung.xime.settings.IncognitoState.active)
            runCatching { connection.getTextBeforeCursor(64, 0)?.toString() }.getOrNull()
                ?.takeIf { it.endsWith(delivered) }
                ?.let { com.kingzcheung.xime.settings.EnglishWordMemory.rememberTyped(SchemaManager.getRimeDir(this), it) }
        if (isChineseMode) {
            if (!isPaste) {
                val commitSessionId = uiState.value.inputSessionId
                val confirmedEdits = SentenceEditPairLearning.takeConfirmedEdits(
                    sessionId = commitSessionId,
                    committedText = delivered,
                    incognito = com.kingzcheung.xime.settings.IncognitoState.active,
                )
                if (confirmedEdits.isNotEmpty()) {
                    val rimeDir = SchemaManager.getRimeDir(this)
                    val nowMs = System.currentTimeMillis()
                    serviceScope.launch(Dispatchers.IO) {
                        SentenceEditPairLearning.persistConfirmedEdits(
                            rimeUserDir = rimeDir,
                            sessionId = commitSessionId,
                            confirmed = confirmedEdits,
                            nowMs = nowMs,
                        ) { fb ->
                            predictionManager.recordSentenceEditAssociationFeedback(
                                fb.leftCommittedCtx, fb.sentenceBefore, fb.start, fb.end,
                                fb.originalWord, fb.chosenWord, fb.sentenceAfter,
                            )
                        }
                    }
                }
            }
            val before = runCatching { connection.getTextBeforeCursor(25, 0)?.toString() }.getOrNull()
            // 有的宿主（抖音直播间评论框等）上屏后马上问，回的是空串或上屏前的旧文字：拿它当联想上下文就没有联想。
            // 读到的末尾不是刚上屏的字时不信它，接着记住的上下文往后接。
            predictionManager.committedToEditor(delivered, before)
            if (!isPaste) predictionManager.recordInput(delivered)
        }
        return TextCommitResult.ACCEPTED_HOST
    }

    /** 打出来的汉字按当前输入语言的写法标上（和键盘上一样，见 inputTextLocaleTag）；粘贴的原文不标。 */
    private fun withTextLocale(text: String): CharSequence {
        val profile = uiState.value.inputProfile
        val traditional = SettingsPreferences.getPrefsPublic(this)
            .getBoolean(com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY, false)
        return com.kingzcheung.xime.ui.keyboard.withTextLocale(text,
            com.kingzcheung.xime.ui.keyboard.inputTextLocaleTag(profile.language, profile.scheme, traditional))
    }

    /** 打字统计按输入方式分类：只看当前状态，不看文字。 */
    private fun typingStatsSource(): com.kingzcheung.xime.stats.TypingStatsData.Source {
        val state = uiState.value
        val profile = state.inputProfile
        return when {
            state.isVoiceMode -> com.kingzcheung.xime.stats.TypingStatsData.Source.VOICE
            profile.mode == com.kingzcheung.xime.settings.InputMode.HANDWRITING ||
                (keyboardViewModel.page.value.underlyingPage() as? KeyboardPage.Main)?.type == com.kingzcheung.xime.keyboard.MainType.HANDWRITING ->
                com.kingzcheung.xime.stats.TypingStatsData.Source.HANDWRITING
            state.isAsciiMode || profile.language.typesLettersDirectly -> com.kingzcheung.xime.stats.TypingStatsData.Source.ENGLISH
            profile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9 -> com.kingzcheung.xime.stats.TypingStatsData.Source.T9
            profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN -> com.kingzcheung.xime.stats.TypingStatsData.Source.DOUBLE_PINYIN
            profile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN -> com.kingzcheung.xime.stats.TypingStatsData.Source.PINYIN
            else -> com.kingzcheung.xime.stats.TypingStatsData.Source.OTHER
        }
    }

    private var typingStatsComboProfile: com.kingzcheung.xime.settings.InputProfile? = null
    private var typingStatsComboKey = -1
    private var typingStatsComboValue: com.kingzcheung.xime.stats.TypingStatsCombo? = null

    /** 打字统计按「语言 · 方案 · 布局」分开记；同一状态连续上屏时复用上一次的结果，不在打字路径上拼字符串。 */
    private fun typingStatsCombo(source: com.kingzcheung.xime.stats.TypingStatsData.Source,
        softKeyboard: Boolean): com.kingzcheung.xime.stats.TypingStatsCombo {
        val profile = uiState.value.inputProfile
        val key = source.ordinal * 2 + if (softKeyboard) 1 else 0
        typingStatsComboValue?.let { if (profile === typingStatsComboProfile && key == typingStatsComboKey) return it }
        val layout = profile.layout
        val combo = com.kingzcheung.xime.stats.TypingStatsCombo.of(source,
            languageId = profile.language.id, languageName = profile.language.displayName,
            schemeId = profile.scheme.id, schemeName = profile.scheme.displayName,
            layoutId = layout.id, layoutName = layout.displayName,
            // 用户自建的布局名字是用户写的，不进统计；内置字母布局（Colemak 等）照常记名字。
            customLayout = layout.id.startsWith("custom_pinyin_"),
            lettersDirect = profile.language.typesLettersDirectly && profile.scheme == com.kingzcheung.xime.settings.InputScheme.DIRECT,
            hardwareKeyboard = !softKeyboard)
        typingStatsComboProfile = profile
        typingStatsComboKey = key
        typingStatsComboValue = combo
        return combo
    }

    /**
     * 键盘这一下要改的输入框：焦点在键盘自己的输入框（新增固定、剪贴板搜索、工具面板）时是那个框，否则是应用的。
     * 清空、撤回、左右滑删除、Ctrl 键、自定义手势都走这里，不能把操作落到后面应用的输入框
     * （用户 11-03：新增固定里上滑清空没反应，其实清的是后面应用的框）。主线程调用。
     */
    internal fun editorConnection(): InputConnection? {
        val target = uiState.value.inputTarget
        if (!target.isInternal) return currentInputConnection
        return target.editText()?.let(schemaController::internalConnectionFor)
    }

    /**
     * 编码光标在最前面时按删除：删输入框里编码前面的一个字，编码不动。输入框里显示编码时，
     * 组合区起点就是光标，按组合区之前删；编码显示在候选栏时就是删光标前的字。
     */
    internal fun deleteBeforeComposition() {
        if (uiState.value.inputTarget.isInternal) return
        currentInputConnection?.deleteSurroundingTextInCodePoints(1, 0)
    }

    /** 退格：开着「输入成对符号」且光标夹在一对空符号中间时两边一起删，否则照常发退格键。 */
    internal fun sendDeleteKey() {
        PairedSymbols.invalidatePendingCaretCheck()
        val recentlyConverted = lastSmartPunctuationLiteral
        lastSmartPunctuationLiteral = null
        pendingSmartPunctuation = null
        pendingSmartPunctuationCaret = null
        // 仅在刚删除智能标点转换结果的那一次退格后置位；继续连续删除其他字符时自动清零。
        skipSmartPunctuationLiteral = recentlyConverted
        noteKeyboardVoiceDeletion()
        if (SettingsPreferences.isPairedSymbolsEnabled(this) && !shouldSkipPairedSymbols() && deleteEmptyPairAroundCursor()) return
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    internal fun deleteKaomojiBeforeCursor(picked: String?): String? {
        val state = candidateState.value
        if (inputReadiness.ticket() == null || state.isComposing || state.inputText.isNotEmpty() ||
            state.preeditText.isNotEmpty() || state.pendingEnglishText.isNotEmpty() || t9PartialSegments.isNotEmpty()) return null
        val target = uiState.value.inputTarget
        val limit = KaomojiData.maxFaceLength
        if (target.isInternal) {
            val editor = target.editText() ?: return null
            val text = editor.text ?: return null
            val end = editor.selectionEnd
            if (end !in 1..text.length || end != editor.selectionStart) return null
            val before = text.subSequence((end - limit).coerceAtLeast(0), end)
            val face = KaomojiData.faceBeforeCursor(before, picked) ?: return null
            text.delete(end - face.length, end)
            return face
        }
        val connection = currentInputConnection ?: return null
        // Check the host's live selection and text instead of the prediction cache.
        val host = (connection as? TrackedInputConnection)?.base ?: connection
        val deleted = runCatching {
            val surrounding = host.readSurroundingWindow(limit, 0, 0)
            val before = if (surrounding != null) {
                val end = surrounding.selectionEnd
                if (end != surrounding.selectionStart || end !in 0..surrounding.text.length) return null
                surrounding.text.subSequence(0, end)
            } else {
                if (!host.getSelectedText(0).isNullOrEmpty()) return null
                host.getTextBeforeCursor(limit, 0)
            }
            val face = KaomojiData.faceBeforeCursor(before, picked) ?: return null
            face.takeIf { connection.deleteSurroundingText(it.length, 0) }
        }.getOrNull() ?: return null
        predictionManager.invalidatePendingPredictions()
        candidateState.value = candidateState.value.copy(associationCandidates = emptyList())
        return deleted
    }

    private fun deleteEmptyPairAroundCursor(): Boolean {
        val target = uiState.value.inputTarget
        if (target.isInternal) {
            val editor = target.editText() ?: return false
            val editable = editor.text ?: return false
            val start = editor.selectionStart
            if (start <= 0 || start != editor.selectionEnd || start >= editable.length) return false
            if (!PairedSymbols.isEmptyPairAround(editable.subSequence(start - 1, start),
                    editable.subSequence(start, editable.length))) return false
            editable.delete(start - 1, start + 1)
            return true
        }
        return currentInputConnection?.deleteEmptyPairAroundCursor() == true
    }

    /** 当前编辑目标的绝对光标位置，供手写候选验证文字所属位置。 */
    internal fun currentEditorCursorPosition(): Int? {
        val editor = uiState.value.inputTarget.editText()
        if (editor != null) return editor.selectionEnd.takeIf { it >= 0 }
        val extracted = currentInputConnection?.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        return extracted?.takeIf { it.startOffset >= 0 && it.selectionEnd >= 0 }
            ?.let { it.startOffset + it.selectionEnd }
    }

    /**
     * 光标前文本与 expected 相同时替换为 replacement，返回是否替换成功。
     * 焦点在输入法内部编辑器时作用于对应 EditText，否则宿主 InputConnection。
     * 不匹配时不做任何操作（调用方决定降级策略）。需在主线程调用。
     */
    internal fun updateFavoriteMatchesAfterCommit(delivered: String) {
        if (applicationContext == null || uiState.value.inputTarget.isInternal ||
            !com.kingzcheung.xime.clipboard.favoriteTriggerCapsuleEnabled(this)
        ) {
            if (candidateState.value.favoriteMatches.isNotEmpty()) {
                candidateState.value = candidateState.value.copy(favoriteMatches = emptyList())
            }
            return
        }
        val matches = com.kingzcheung.xime.clipboard.ClipboardFavoriteStore
            .getInstance(this)
            .matchCommitted(delivered)
        val current = candidateState.value
        if (matches != current.favoriteMatches) {
            candidateState.value = current.copy(
                favoriteMatches = matches,
                isShowingRecentClipboard = if (matches.isNotEmpty()) false else current.isShowingRecentClipboard,
            )
        }
    }

    internal fun selectFavoriteMatch(match: com.kingzcheung.xime.clipboard.FavoriteTriggerMatch) {
        predictionManager.invalidatePendingPredictions()
        val replaced = replaceBeforeCursor(match.matchedToken, match.text)
        candidateState.value = candidateState.value.copy(
            favoriteMatches = emptyList(),
            associationCandidates = emptyList(),
        )
        if (replaced) {
            feedbackManager.clipboardCommitFeedback(composeViewRef)
            val after = runCatching { currentInputConnection?.getTextBeforeCursor(25, 0)?.toString() }.getOrNull()
            if (after != null) predictionManager.replaceCommittedText(after)
        }
    }

    internal fun replaceBeforeCursor(expected: String, replacement: String): Boolean {
        val target = uiState.value.inputTarget
        if (target.isInternal) {
            val et = target.editText() ?: return false
            if (et.selectionStart != et.selectionEnd) return false
            val selStart = et.selectionStart.coerceAtLeast(0)
            val start = (selStart - expected.length).coerceAtLeast(0)
            val before = et.text?.substring(start, selStart)
            if (before != expected) return false
            et.text?.replace(start, selStart, replacement)
            try { et.setSelection(start + replacement.length) } catch (_: Exception) {}
            return true
        }
        val ic = currentInputConnection ?: return false
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        val before = runCatching {
            ic.getTextBeforeCursor(expected.length, 0)?.toString()
        }.getOrNull()
        if (before != expected) return false
        var replaced = false
        ic.beginBatchEdit()
        try {
            if (!ic.deleteSurroundingText(expected.length, 0)) return false
            replaced = if ('\n' in replacement) ic.commitPhraseLines(replacement) else ic.commitText(replacement, 1)
        } finally {
            ic.endBatchEdit()
        }
        return replaced
    }

    
    
}
