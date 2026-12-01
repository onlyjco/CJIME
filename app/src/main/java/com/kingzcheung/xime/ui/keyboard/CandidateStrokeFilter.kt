package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.composed
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** The packaged Rime stroke table may give a character more than one valid spelling. */
internal class CandidateStrokeTable(private val codes: Map<String, List<String>>) {
    fun matches(text: String, prefix: String): Boolean {
        if (prefix.isEmpty()) return true
        if (text.isEmpty()) return false
        val first = text.substring(0, Character.charCount(text.codePointAt(0)))
        return codes[first]?.any { code ->
            code.length >= prefix.length && prefix.indices.all { i ->
                code[i] == prefix[i] || prefix[i] == 'N' && (code[i] == 'n' || code[i] == 'p')
            }
        } == true
    }
    companion object {
        fun load(context: Context): CandidateStrokeTable {
            val rows = HashMap<String, MutableList<String>>()
            context.assets.open("rime_chinese/stroke.dict.yaml").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val fields = line.split('\t', limit = 3)
                    if (fields.size >= 2 && fields[0].isNotEmpty() && fields[1].isNotEmpty() &&
                        fields[1].all { it in "hspnz" }) rows.getOrPut(fields[0]) { mutableListOf() }.add(fields[1])
                }
            }
            return CandidateStrokeTable(rows)
        }
    }
}

@Composable
internal fun rememberCandidateStrokeTable(): CandidateStrokeTable? {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val table by produceState<CandidateStrokeTable?>(null, context) {
        value = withContext(Dispatchers.IO) { runCatching { CandidateStrokeTable.load(context) }.getOrNull() }
    }
    return table
}

/** N is an ambiguous left-falling dot/撇: show 点, but match either code. */
internal fun classifyCandidateStroke(points: List<Offset>, density: Float = 1f): Char? {
    if (points.size < 2) return null
    val start = points.first(); val end = points.last()
    val dx = end.x - start.x; val dy = end.y - start.y
    var path = 0f
    for (i in 1 until points.size) path += (points[i] - points[i - 1]).getDistance()
    if (path < 4f * density) return null
    val straight = (end - start).getDistance()
    if (path > straight * 1.35f && path - straight > 6f * density) return 'z'
    // A dot can be quite long or steep; a nearly straight vertical drag remains 竖.
    // Left-falling dots may also be short 撇, so preserve both readings in the filter.
    val minimumDotLean = if (path <= 32f * density) 0.15f else 0.25f
    if (path <= 64f * density && dy > 0f && abs(dy) >= abs(dx) * 0.4f && abs(dx) >= abs(dy) * minimumDotLean)
        return if (dx < 0f) 'N' else 'n'
    if (abs(dx) > abs(dy) * 1.6f) return 'h'
    if (abs(dy) > abs(dx) * 2.2f) return if (dy > 0f) 's' else null
    if (dy < 0f && abs(dy) > abs(dx) * 1.2f) return null
    return if (dx < 0f) 'p' else 'n'
}

internal fun Modifier.candidateStrokeGesture(
    enabled: Boolean,
    onStroke: (Char) -> Unit,
    onDrawing: (Boolean) -> Unit = {},
    onInk: (Offset?) -> Unit = {},
): Modifier = if (!enabled) this else composed {
    val current = rememberUpdatedState(onStroke)
    val drawing = rememberUpdatedState(onDrawing)
    val ink = rememberUpdatedState(onInk)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Modifier.onGloballyPositioned { coordinates = it }.pointerInput(Unit) {
        val points = ArrayList<Offset>()
        fun append(point: Offset) {
            points.add(point)
            coordinates?.takeIf { it.isAttached }?.localToRoot(point)?.let { ink.value(it) }
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                ?: return@awaitEachGesture
            drawing.value(true)
            points.clear(); ink.value(null)
            append(down.position)
            append(start.position)
            try {
                val finished = drag(start.id) { change ->
                    change.historical.forEach { append(it.position) }
                    append(change.position)
                    change.consume()
                }
                if (finished) classifyCandidateStroke(points, density)?.let { current.value(it) }
            } finally {
                drawing.value(false); points.clear(); ink.value(null)
            }
        }
    }
}

internal fun candidateStrokeLabel(code: String): String = code.map {
    when (it) { 'h' -> '一'; 's' -> '丨'; 'p' -> '丿'; 'n', 'N' -> '丶'; else -> '乛' }
}.joinToString("")

internal enum class KeyboardAreaStrokeDecision {
    WAIT,
    YIELD_TO_KEY,
    ACTIVATE,
}

/**
 * 判定按键区拖动是否应激活笔画筛选，或让位给单键上下滑符号：
 * - 向上滑（含拇指自然斜上滑）不是汉字五笔画，越过起滑距离后立刻让位给单键上滑符号/数字/快捷动作；
 * - 开启按键滑动符号时（无论是否已划出笔画），垂直及微斜向下滑先保留给单键下滑符号，
 *   只有拖出更长的跨行竖线（[downwardActivationPx] / [downwardMinActivationMs]）才激活为「丨」；
 * - 横、撇、捺、折维持原灵敏阈值。
 */
internal fun evaluateKeyboardAreaStrokeActivation(
    dx: Float,
    dy: Float,
    elapsedMs: Long,
    touchSlopPx: Float,
    activationPx: Float,
    minActivationMs: Long,
    deferDownwardSwipe: Boolean,
    downwardActivationPx: Float,
    downwardMinActivationMs: Long = 140L,
): KeyboardAreaStrokeDecision {
    val absDx = abs(dx)
    val absDy = abs(dy)
    if (dy < 0f && absDy >= touchSlopPx * 1.25f && absDy > absDx * 0.7f) {
        return KeyboardAreaStrokeDecision.YIELD_TO_KEY
    }
    val distance = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
    val isDownwardSwipeZone = dy > 0f && absDy > absDx * 1.05f
    if (deferDownwardSwipe && isDownwardSwipeZone) {
        return if (elapsedMs >= downwardMinActivationMs && distance >= downwardActivationPx) {
            KeyboardAreaStrokeDecision.ACTIVATE
        } else {
            KeyboardAreaStrokeDecision.WAIT
        }
    }
    return if (elapsedMs >= minActivationMs && distance >= activationPx) {
        KeyboardAreaStrokeDecision.ACTIVATE
    } else {
        KeyboardAreaStrokeDecision.WAIT
    }
}

/**
 * 有候选时直接在按键区画笔画筛选候选：在 [PointerEventPass.Initial] 监听拖动，
 * 短点击不消费事件以保证正常打字；纯上滑立刻让位给单键上滑符号；开启符号滑动且未进入连续笔画筛选时，
 * 短距离垂直下滑留给下滑符号，长距离跨行竖划才激活为「丨」；起笔避开底排、退格键、Shift 键与九键左侧标点栏，
 * 多指快速连打时立即放弃以免打断输入。
 */
internal fun Modifier.keyboardAreaStrokeGesture(
    enabled: Boolean,
    isT9: Boolean,
    canTrigger: () -> Boolean,
    deferDownwardSwipe: () -> Boolean = { false },
    downwardActivationDp: Float = 68f,
    onStroke: (Char) -> Unit,
    onDrawing: (Boolean) -> Unit = {},
    onInk: (Offset?) -> Unit = {},
): Modifier = if (!enabled) this else composed {
    val currentCanTrigger by rememberUpdatedState(canTrigger)
    val currentDeferDownward by rememberUpdatedState(deferDownwardSwipe)
    val currentDownwardActivationDp by rememberUpdatedState(downwardActivationDp)
    val currentOnStroke by rememberUpdatedState(onStroke)
    val currentOnDrawing by rememberUpdatedState(onDrawing)
    val currentOnInk by rememberUpdatedState(onInk)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Modifier.onGloballyPositioned { coordinates = it }.pointerInput(isT9) {
        val points = ArrayList<Offset>()
        fun append(point: Offset) {
            points.add(point)
            coordinates?.takeIf { it.isAttached }?.localToRoot(point)?.let { currentOnInk(it) }
        }
        val activationPx = maxOf(viewConfiguration.touchSlop * 3.5f, 34.dp.toPx())
        val minStrokePathPx = 40.dp.toPx()
        val minActivationMs = 75L
        val minCommitMs = 90L
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed || !currentCanTrigger()) return@awaitEachGesture
            val w = size.width.toFloat().coerceAtLeast(1f)
            val h = size.height.toFloat().coerceAtLeast(1f)
            val rx = down.position.x / w
            val ry = down.position.y / h
            // 底排交给空格键自身开关与符号/回车键；九键避开左标点栏与右功能列，26/14 键避开 Shift 与退格键。
            if (ry > 0.76f) return@awaitEachGesture
            if (isT9) {
                if (rx < 0.18f || rx > 0.78f) return@awaitEachGesture
            } else {
                if (ry > 0.50f && (rx < 0.14f || rx > 0.86f)) return@awaitEachGesture
            }
            var drawing = false
            points.clear()
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    // 多指并发打字：未进入画笔态前立刻让出。
                    if (!drawing && event.changes.count { it.pressed } > 1) break
                    if (!drawing) {
                        if (!change.pressed) break
                        if (change.isConsumed || !currentCanTrigger()) break
                        val elapsedMs = change.uptimeMillis - down.uptimeMillis
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        val downActivationPx = maxOf(activationPx, currentDownwardActivationDp.dp.toPx())
                        when (evaluateKeyboardAreaStrokeActivation(
                            dx = dx,
                            dy = dy,
                            elapsedMs = elapsedMs,
                            touchSlopPx = viewConfiguration.touchSlop,
                            activationPx = activationPx,
                            minActivationMs = minActivationMs,
                            deferDownwardSwipe = currentDeferDownward(),
                            downwardActivationPx = downActivationPx,
                        )) {
                            KeyboardAreaStrokeDecision.YIELD_TO_KEY -> break
                            KeyboardAreaStrokeDecision.WAIT -> Unit
                            KeyboardAreaStrokeDecision.ACTIVATE -> {
                                drawing = true
                                currentOnDrawing(true)
                                currentOnInk(null)
                                append(down.position)
                                change.historical.forEach { append(it.position) }
                                append(change.position)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } else {
                        change.historical.forEach { append(it.position) }
                        append(change.position)
                        event.changes.forEach { it.consume() }
                        if (!change.pressed) {
                            val elapsedMs = change.uptimeMillis - down.uptimeMillis
                            var pathLen = 0f
                            for (i in 1 until points.size) pathLen += (points[i] - points[i - 1]).getDistance()
                            if (elapsedMs >= minCommitMs && pathLen >= minStrokePathPx) {
                                classifyCandidateStroke(points, density)?.let { currentOnStroke(it) }
                            }
                            break
                        }
                    }
                }
            } finally {
                if (drawing) {
                    currentOnDrawing(false)
                    currentOnInk(null)
                }
                points.clear()
            }
        }
    }
}

/**
 * 候选栏未展开时从空格起笔触发笔画筛选的控制器。
 * [canTrigger] 在滑动瞬间按需读取候选态，避免把候选更新扩散到整块键盘重组。
 */
internal class SpaceStrokeController(
    val canTrigger: () -> Boolean,
    val onDrawingChanged: (Boolean) -> Unit,
    val onInkPoint: (Offset?) -> Unit,
    val onStrokeTriggered: (Char) -> Unit,
)

internal val LocalSpaceStrokeController = staticCompositionLocalOf<SpaceStrokeController?> { null }

internal val LocalStrokeFilterBackspace = staticCompositionLocalOf<(() -> Boolean)?> { null }

internal val LocalStrokeDeleteRelease = staticCompositionLocalOf<(() -> Unit)?> { null }
