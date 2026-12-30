package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.glide.GlideTracker

internal val LocalLetterGlide = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * 滑行时手指走过的轨迹（键盘本地坐标），抬手即清空。
 * [gesture] 在每次确认为滑行时加一：上一笔还没算完的预览对不上就丢掉。
 */
internal class GlideTrail {
    private val buffer = ArrayList<Offset>(128)
    val points: List<Offset> get() = buffer
    var version by mutableIntStateOf(0)
        private set
    var gesture = 0
        private set
    var lastTraceTs: LongArray = LongArray(0)

    fun startGesture() { gesture++ }

    fun updateFrom(source: List<Offset>) {
        val oldSize = buffer.size
        if (oldSize > 0 && source.size >= oldSize && buffer[0] == source[0] && buffer[oldSize - 1] == source[oldSize - 1]) {
            for (i in oldSize until source.size) buffer.add(source[i])
        } else {
            buffer.clear()
            buffer.ensureCapacity(source.size)
            for (i in source.indices) buffer.add(source[i])
        }
        version++
    }

    fun clear() {
        if (buffer.isNotEmpty()) {
            buffer.clear()
            version++
        }
    }
}

private class GlideTrailScratch {
    val rev = ArrayList<Offset>(96)
    var dist = FloatArray(96)
    var left = Array(96) { Offset.Zero }
    var right = Array(96) { Offset.Zero }

    fun ensureCapacity(n: Int) {
        if (dist.size < n) {
            val cap = maxOf(n, dist.size * 2)
            dist = FloatArray(cap)
            left = Array(cap) { Offset.Zero }
            right = Array(cap) { Offset.Zero }
        }
    }
}

/**
 * 滑行实时预览的后台识别：每笔一份（[gesture]），[english] 是这一笔开头取的英文上下文规则。
 * 同一时间只有一个 [job]；它在算或歇着时手指又动了就记 [moved]，算完歇够再按最新轨迹算一次。
 */
internal class GlidePreviewJob {
    var gesture = -1
        private set
    var job: kotlinx.coroutines.Job? = null
    var moved = false
    var points: (() -> Triple<FloatArray, FloatArray, LongArray>)? = null
    var english: ((List<com.kingzcheung.xime.glide.GlideCandidate>, (String) -> String) -> GlideEnglishPreview)? = null
    /** 中文：这一笔开头取的前文，预览和抬手后按同一前文选编码。 */
    var left: String? = null
    /** 中文：这一笔开头捕获的是否自定义键宽，预览和抬手共用同一校准桶，避免逐帧解码样式 JSON。 */
    var customWidths: Boolean = false
    /** 防抖与稳定前缀状态：按累计弧长判移动防回环漏算，同一编码不重复发 Rime 并清空 pendingCode 防 A→B→A→B 误确认。 */
    var lastSentCode: String = ""
    var pendingCode: String = ""
    var lastDecodeArcLen: Float = 0f
    var lastSentArcLen: Float = 0f
    private var lastCount = -1
    private var lastTipX = 0f
    private var lastTipY = 0f
    private var lastTipTime = 0L

    /** 弧长与点数防抖：保持调度节奏不变，仅在手指抖动或轨迹未前进时跳过冗余解码。 */
    fun needsDecode(xs: FloatArray, ys: FloatArray, ts: LongArray, minArcStepPx: Float = 8f): Boolean {
        val n = xs.size
        if (n == 0) return false
        val x = xs[n - 1]
        val y = ys[n - 1]
        val t = ts.getOrElse(n - 1) { 0L }
        if (lastCount >= 0 && n == lastCount && t - lastTipTime < GLIDE_PREVIEW_INTERVAL_MS) return false
        if (lastCount >= 0 && kotlin.math.hypot((x - lastTipX).toDouble(), (y - lastTipY).toDouble()) < minArcStepPx &&
            t - lastTipTime < GLIDE_PREVIEW_INTERVAL_MS * 2) return false
        lastCount = n
        lastTipX = x
        lastTipY = y
        lastTipTime = t
        return true
    }

    fun start(gesture: Int) {
        job?.cancel(); job = null
        this.gesture = gesture
        moved = false
        points = null
        english = null
        left = null
        lastSentCode = ""
        pendingCode = ""
        lastDecodeArcLen = 0f
        lastSentArcLen = 0f
        lastCount = -1
    }

    fun stop() {
        job?.cancel(); job = null; points = null
        lastSentCode = ""
        pendingCode = ""
        lastDecodeArcLen = 0f
        lastSentArcLen = 0f
        lastCount = -1
    }
}

data class GlideEnglishPreview(val text: String, val candidates: List<String>, val sentenceStart: Boolean? = null)

/** 实时预览两次识别之间至少隔这么久；收紧至 36ms 提升跟手度，并配合位移门限避免静止空算。 */
internal const val GLIDE_PREVIEW_INTERVAL_MS = 36L

/**
 * 在字母区上方观察触摸（Initial 阶段，先于按键）。确认是滑行后才消费事件，
 * 按键随即取消自己的点按、上下滑和长按；确认之前一律不干预。
 * [rootOrigin] 把本地坐标换到按键记录位置所用的根坐标。
 */
@Composable
internal fun Modifier.glideTyping(
    enabled: Boolean,
    letterGeometry: LetterGeometry?,
    rootOrigin: () -> Offset,
    trail: GlideTrail,
    onTrace: (xs: FloatArray, ys: FloatArray) -> Unit,
    /** 确认为滑行后手指每移动一批调用一次（实时预览用），参数取当前整条轨迹（根坐标+时间戳），只能在主线程调用。 */
    onProgress: ((points: () -> Triple<FloatArray, FloatArray, LongArray>) -> Unit)? = null,
    onEnd: (() -> Unit)? = null,
    /** 刚确认接管为滑行时调用一次（早于抬手，用于「连滑自动上屏前词」立即提交上一笔候选）。 */
    onClaimed: (() -> Unit)? = null,
): Modifier {
    // 回调每次重组都会换新，不能作为 pointerInput 的 key，否则正在进行的滑行会被打断。
    val currentOnTrace by rememberUpdatedState(onTrace)
    val currentOnProgress by rememberUpdatedState(onProgress)
    val currentOnEnd by rememberUpdatedState(onEnd)
    val currentOnClaimed by rememberUpdatedState(onClaimed)
    val currentOrigin by rememberUpdatedState(rootOrigin)
    val holdMs by rememberUpdatedState(LocalKeyboardInputPreferences.current.glideHoldMs)
    if (!enabled || letterGeometry == null) return this
    return pointerInput(letterGeometry, trail) { awaitEachGesture {
        var next: PointerInputChange? = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // 先点一个字母紧接着就划（用户 11-11「先打一个字再划…划了就没了」）：点字母的手指还没抬，划的手指已经按下。
        // 以前看到第二根手指就放弃，要等所有手指抬起才看下一笔，这一划什么都不出；现在改跟后按下的那根，
        // 前一根照常由按键按点按算。已经接管的滑行中途再按下手指仍不理会。
        while (next != null) {
            val down: PointerInputChange = next ?: break
            next = null
            val keys = letterGeometry.snapshot()
            if (keys.size < 26) break
            val origin = currentOrigin()
            val tracker = GlideTracker(keys, viewConfiguration.touchSlop,
                down.position.x + origin.x, down.position.y + origin.y, down.uptimeMillis, holdMs)
            val local = arrayListOf(down.position)
            var traced = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (!tracker.claimed) {
                        val another = event.changes.firstOrNull { it.id != down.id && it.changedToDownIgnoreConsumed() }
                        if (another != null) { next = another; break }
                    }
                    // 这根手指不是滑行（按在功能键上、按住后才动、被按键自己的手势拿走）或已抬起：
                    // 别的手指还按着时等下一根新按下的手指，都抬起了这次触摸结束。
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || tracker.abandoned || (!tracker.claimed && change.isConsumed)) {
                        next = awaitNextDown(event)
                        break
                    }
                    // 抬手也是最后一个轨迹点：短滑行可能在这里才到达相邻字母。
                    // 历史采样必须用各自的时刻，不能把整批都算成最后一刻。
                    change.historical.forEach { sample ->
                        local += sample.position
                        tracker.move(sample.position.x + origin.x, sample.position.y + origin.y, sample.uptimeMillis, change.uptimeMillis)
                    }
                    local += change.position
                    tracker.move(change.position.x + origin.x, change.position.y + origin.y, change.uptimeMillis)
                    if (tracker.abandoned) { next = awaitNextDown(event); break }
                    if (!change.pressed) {
                        if (tracker.claimed) {
                            // 直到 UP 才首次达标接管的短划也必须递增 gesture，防止沿用上一笔的 previewGesture 与旧前文。
                            if (trail.points.isEmpty()) trail.startGesture()
                            change.consume()
                            traced = true
                            val xs = tracker.xs(); val ys = tracker.ys(); val ts = tracker.ts()
                            trail.lastTraceTs = ts
                            // 「贡献滑行轨迹」页开着时才有人收，平时直接返回。
                            com.kingzcheung.xime.glide.GlideSampleRecorder.record("qwerty", keys, xs, ys, ts)
                            currentOnTrace(xs, ys)
                        } else next = awaitNextDown(event)
                        break
                    }
                    if (tracker.claimed) {
                        if (trail.points.isEmpty()) {
                            trail.startGesture()
                            currentOnClaimed?.invoke()
                        }
                        change.consume()
                        trail.updateFrom(local)
                        currentOnProgress?.invoke { Triple(tracker.xs(), tracker.ys(), tracker.ts()) }
                    }
                }
            } finally {
                if (tracker.claimed && !traced) currentOnEnd?.invoke()
                trail.clear()
            }
        }
    } }
}

/**
 * 跟着的手指不是滑行时，其余手指还按着就等下一根新按下的手指（返回它），都抬起了返回空。
 * [last] 是刚处理完的那一批事件（为空时先等下一批）。九键滑行也用它。
 */
internal suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.awaitNextDown(
    last: androidx.compose.ui.input.pointer.PointerEvent?,
): PointerInputChange? {
    var event = last
    while (true) {
        if (event != null && event.changes.none { it.pressed }) return null
        event = awaitPointerEvent(PointerEventPass.Initial)
        event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }?.let { return it }
    }
}

/**
 * 滑行轨迹（用户 11-10 对照 Gboard 截图：原来 5dp 的半透明灰线又细又淡，整条留到抬手，盖住一片键）。
 * 现在只画手指最近走过的 [GLIDE_TRAIL_LENGTH] 一段：手指处最粗最实，往后渐细渐淡；颜色用主题强调色，
 * 强调色是灰色（饱和度低）时换成醒目的蓝，深浅主题都看得清。
 */
@Composable
internal fun GlideTrailOverlay(trail: GlideTrail, color: Color, modifier: Modifier = Modifier) {
    val stroke = glideTrailColor(color)
    val path = remember { Path() }
    val scratch = remember { GlideTrailScratch() }
    Canvas(modifier) {
        // 只在绘制阶段订阅版本号，避免每次 MOVE 触发重组并复用绘制数组消除逐帧分配。
        if (trail.version < 0) return@Canvas
        val raw = trail.points
        if (raw.size < 2) return@Canvas
        val tail = GLIDE_TRAIL_LENGTH.toPx()
        val head = GLIDE_TRAIL_HEAD_WIDTH.toPx()
        val thin = GLIDE_TRAIL_TAIL_WIDTH.toPx()

        // 从手指往回截取最近 tail 长度的轨迹点，并过滤过近重复点，避免折角法线抖动。
        val rev = scratch.rev
        rev.clear()
        rev.add(raw.last())
        var walked = 0f
        for (i in raw.size - 2 downTo 0) {
            val prev = rev.last()
            val cur = raw[i]
            val seg = (prev - cur).getDistance()
            if (seg < 0.75f) continue
            if (walked + seg >= tail) {
                val frac = ((tail - walked) / seg).coerceIn(0f, 1f)
                rev.add(Offset(prev.x + (cur.x - prev.x) * frac, prev.y + (cur.y - prev.y) * frac))
                break
            }
            rev.add(cur)
            walked += seg
        }
        if (rev.size < 2) return@Canvas
        // 转为从尾(0)到头(n-1)
        rev.reverse()
        val n = rev.size
        scratch.ensureCapacity(n)

        // 计算每个点到尾部的累计弧长，用于平滑渐变宽度（尾细头粗）。
        val dist = scratch.dist
        dist[0] = 0f
        var total = 0f
        for (i in 1 until n) {
            total += (rev[i] - rev[i - 1]).getDistance()
            dist[i] = total
        }
        if (total < 0.5f) return@Canvas

        // 计算平滑左右轮廓点，用单一闭合 Path 一次性填充，彻底消除分段圆帽叠色产生的点状残留。
        val left = scratch.left
        val right = scratch.right
        for (i in 0 until n) {
            val prev = rev[(i - 1).coerceAtLeast(0)]
            val next = rev[(i + 1).coerceAtMost(n - 1)]
            var tx = next.x - prev.x
            var ty = next.y - prev.y
            val tLen = kotlin.math.hypot(tx, ty)
            if (tLen > 1e-3f) {
                tx /= tLen; ty /= tLen
            } else {
                tx = 1f; ty = 0f
            }
            val nx = -ty
            val ny = tx
            val progress = (dist[i] / total).coerceIn(0f, 1f)
            val halfW = (thin + (head - thin) * progress) * 0.5f
            val p = rev[i]
            left[i] = Offset(p.x + nx * halfW, p.y + ny * halfW)
            right[i] = Offset(p.x - nx * halfW, p.y - ny * halfW)
        }

        path.reset()
        path.moveTo(left[0].x, left[0].y)
        for (i in 1 until n - 1) {
            val midX = (left[i].x + left[i + 1].x) * 0.5f
            val midY = (left[i].y + left[i + 1].y) * 0.5f
            path.quadraticTo(left[i].x, left[i].y, midX, midY)
        }
        path.lineTo(left[n - 1].x, left[n - 1].y)

        // 头部圆弧收口
        val tip = rev[n - 1]
        val prevTip = rev[n - 2]
        var htx = tip.x - prevTip.x
        var hty = tip.y - prevTip.y
        val hLen = kotlin.math.hypot(htx, hty)
        if (hLen > 1e-3f) {
            htx /= hLen; hty /= hLen
        } else {
            htx = 1f; hty = 0f
        }
        val tipRadius = head * 0.5f
        val tipApex = Offset(tip.x + htx * tipRadius, tip.y + hty * tipRadius)
        path.quadraticTo(left[n - 1].x + htx * tipRadius, left[n - 1].y + hty * tipRadius, tipApex.x, tipApex.y)
        path.quadraticTo(right[n - 1].x + htx * tipRadius, right[n - 1].y + hty * tipRadius, right[n - 1].x, right[n - 1].y)

        for (i in n - 2 downTo 1) {
            val midX = (right[i].x + right[i - 1].x) * 0.5f
            val midY = (right[i].y + right[i - 1].y) * 0.5f
            path.quadraticTo(right[i].x, right[i].y, midX, midY)
        }
        path.lineTo(right[0].x, right[0].y)
        path.close()

        val startPt = rev.first()
        val endPt = rev.last()
        if ((endPt - startPt).getDistance() >= 1f) {
            drawPath(
                path = path,
                brush = Brush.linearGradient(
                    colors = listOf(stroke.copy(alpha = stroke.alpha * 0.15f), stroke),
                    start = startPt,
                    end = endPt,
                ),
            )
        } else {
            drawPath(path = path, color = stroke)
        }
    }
}

/** 轨迹颜色：强调色够鲜艳就用它，灰色系主题（饱和度不到 0.3）换成蓝色。 */
internal fun glideTrailColor(accent: Color): Color {
    val max = maxOf(accent.red, accent.green, accent.blue)
    val min = minOf(accent.red, accent.green, accent.blue)
    val saturation = if (max <= 0f) 0f else (max - min) / max
    return if (saturation >= 0.3f) accent.copy(alpha = 0.9f) else GLIDE_TRAIL_FALLBACK
}

internal val GLIDE_TRAIL_FALLBACK = Color(0xE6448AFF)
internal val GLIDE_TRAIL_LENGTH = 240.dp
internal val GLIDE_TRAIL_HEAD_WIDTH = 10.dp
internal val GLIDE_TRAIL_TAIL_WIDTH = 2.dp
