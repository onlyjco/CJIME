package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 按住空格说话时浮出的三段弧形指挥带：左翼（普通锁定）、中核（取消）、右翼（连续语音锁定）。
 * 左右锁定触发区严格沿按钮圆弧外切延伸至键区顶/侧边，其余上方区域全部归取消按钮。
 */
@Stable
internal class SpaceVoiceLockState {
    /** 键区（放锁按钮的那一层）在 Compose 根里的位置。 */
    var host: Rect = Rect.Zero
    /** 分体九键等场景下覆盖的锚定半区（根坐标）；为空时回退使用 [host]。 */
    var anchorHost: Rect = Rect.Zero
    /** 空格在 Compose 根里的位置。 */
    var space: Rect = Rect.Zero
    /** 按钮尺寸（像素）；键盘外没量过时为 null，不能锁定。 */
    var metrics: SpaceVoiceLockMetrics? = null
    /** 这次长按开了麦、手指还按着：指挥带显示。 */
    var holding by mutableStateOf(false)
    /** 手指在某一把锁上：松手就锁定。 */
    var armed by mutableStateOf(false)
    /** 手指在哪一把锁上：-1 左（普通锁定）、1 右（连续语音锁定）、0 都不在。 */
    var side by mutableIntStateOf(0)
    /** 这次按住说话开了「上滑取消」：中间出取消按钮。 */
    var cancelShown by mutableStateOf(false)
    /** 手指在取消区：取消按钮高亮放大。 */
    var cancelArmed by mutableStateOf(false)
    /** 已锁定：手指离开也在听，空格写「点按结束」。 */
    var locked by mutableStateOf(false)

    /** 松手就锁定：锁按钮显示且手指到位。 */
    val lockReady: Boolean get() = holding && armed

    internal fun layout(): SpaceVoiceLockLayout? {
        val activeHost = if (anchorHost.width > 0f && anchorHost.height > 0f) anchorHost else host
        return metrics?.let { spaceVoiceLockLayout(activeHost, space, it) }
    }

    /** 手指在哪一把锁的区域里：-1 左、1 右、0 都不在。 */
    fun zoneSide(pointInRoot: Offset): Int = layout()?.sideAt(pointInRoot) ?: 0

    fun zoneContains(pointInRoot: Offset): Boolean = zoneSide(pointInRoot) != 0

    /** 手指在中间的取消按钮上（按钮大出 slop）。 */
    fun cancelButtonContains(pointInRoot: Offset): Boolean {
        val m = metrics ?: return false
        val c = layout()?.cancel ?: return false
        return (pointInRoot - c).getDistance() <= m.radius + m.slop
    }
}

/** 键盘外（设置页预览、测试）没有提供时为 null：长按空格说话照旧，只是没有锁定。 */
internal val LocalSpaceVoiceLock = staticCompositionLocalOf<SpaceVoiceLockState?> { null }

/**
 * 锁按钮的尺寸（像素）。[radius] 按钮半径；[margin] 离键区顶边、两边；[reach] 键盘很宽时按钮离空格两端最远多少；
 * [slop] 取消按钮外扩容差；[zone] 锁定圆弧最大半径；[gap] 锁定区和取消按钮之间至少留多少。
 */
internal data class SpaceVoiceLockMetrics(
    val radius: Float,
    val margin: Float,
    val reach: Float,
    val slop: Float,
    val zone: Float,
    val gap: Float,
)

/** 两把锁的圆心（根坐标）和按钮半径；取消按钮在两把锁正中间、同一高度。 */
internal class SpaceVoiceLockLayout(val left: Offset, val right: Offset, val zone: Float, val buttonRadius: Float = zone) {
    val cancel: Offset get() = Offset((left.x + right.x) / 2f, left.y)

    fun center(side: Int): Offset = if (side < 0) left else right

    /**
     * 左右锁定触发区：分别以左/右锁按钮自身圆弧为边界，向顶边和外侧边垂直/水平外切延伸。
     * 左锁：x <= left.x + r 且 y <= left.y + r，右下角沿圆弧裁切；
     * 右锁：x >= right.x - r 且 y <= right.y + r，左下角沿圆弧裁切；
     * 其余区域全部让给取消按钮。
     */
    fun sideAt(point: Offset): Int {
        val rSq = buttonRadius * buttonRadius
        val dxL = (point.x - left.x).coerceAtLeast(0f)
        val dyL = (point.y - left.y).coerceAtLeast(0f)
        if (dxL * dxL + dyL * dyL <= rSq) return -1
        val dxR = (right.x - point.x).coerceAtLeast(0f)
        val dyR = (point.y - right.y).coerceAtLeast(0f)
        if (dxR * dxR + dyR * dyR <= rSq) return 1
        return 0
    }
}

/**
 * 两把锁的位置：始终以键区（键盘）中心左右对称，消除九键等空格偏心布局带来的整体左/右偏移；
 * 各自尽量靠键区两边（往里 margin），同时离空格两端不超过 reach；两边可用距离不同时取近的那边，保证对称。
 * 键区太窄、放不下两把锁时为 null（不出锁）。
 */
internal fun spaceVoiceLockLayout(host: Rect, space: Rect, m: SpaceVoiceLockMetrics): SpaceVoiceLockLayout? {
    val edge = m.margin + m.radius
    if (host.width < 2f * edge || host.height <= 0f) return null
    val mid = host.center.x
    val maxHalf = host.width / 2f - edge
    val d = if (space.width > 0f) {
        minOf(maxHalf, mid - (space.left - m.reach), (space.right + m.reach) - mid)
    } else maxHalf
    if (d < 2f * m.radius + m.gap) return null
    val y = host.top + minOf(edge, host.height / 2f)
    val zone = minOf(m.zone, maxOf(m.radius + m.slop, d - m.radius - m.gap))
    return SpaceVoiceLockLayout(Offset(mid - d, y), Offset(mid + d, y), zone, m.radius)
}

/**
 * 这一下手指算不算在锁上：在锁定区里就算；松手那一下手指离屏时坐标常会跳一点，之前已经到位的照旧算到位。
 */
internal fun spaceVoiceLockArmed(inZone: Boolean, released: Boolean, wasArmed: Boolean): Boolean =
    inZone || (released && wasArmed)

/** 锁图标往上挪多少（占图标边长）：锁身在下、锁梁细，按视觉重心往上提一点。 */
internal const val SPACE_VOICE_LOCK_ICON_LIFT = 0.06f

/**
 * 上滑取消：手指高过空格顶边一个键高（[yInKey] 是空格自己的坐标），或在中间的取消按钮上；在锁定区里时除外。
 */
internal fun spaceVoiceCancelArmed(lockArmed: Boolean, yInKey: Float, keyHeight: Float, onCancelButton: Boolean = false): Boolean =
    !lockArmed && (yInKey < -keyHeight || onCancelButton)

/** 取消按钮的颜色：浅、深主题上都认得出的红。 */
private val SPACE_VOICE_CANCEL_RED = Color(0xFFE5534B)
private const val VOICE_WAVE_BAR_COUNT = 15

/**
 * 空格长按语音指挥层（铺满键区、不接触摸）：
 * - 主题自适应渐变遮罩压低底层按键，底部留亮让空格提示字清晰可读；
 * - 底部随空格微拱的柔和呼吸弧穹；
 * - 顶部/中段对称胶囊拾频波纹（复用实体键盘音量条圆角胶囊语言，跟随主题色与音量起伏）；
 * - 三段弧形指挥翼片（左翼「锁定」/ 中核「取消」/ 右翼「连续」），保留既有触摸热区几何与无障碍/测试标签。
 */
@Composable
internal fun SpaceVoiceLockLayer(
    state: SpaceVoiceLockState?,
    accent: Color,
    surface: Color,
    modifier: Modifier = Modifier,
    keyboardBg: Color = surface,
    voiceAmplitudeProvider: () -> Float = { 0f },
    voiceNotice: String? = null,
    voiceModelLoading: Boolean = false,
) {
    if (state == null) return
    val density = LocalDensity.current
    val metrics = remember(density) {
        with(density) {
            SpaceVoiceLockMetrics(
                radius = 26.dp.toPx(), margin = 12.dp.toPx(), reach = 168.dp.toPx(),
                slop = 24.dp.toPx(), zone = 64.dp.toPx(), gap = 8.dp.toPx(),
            )
        }
    }
    state.metrics = metrics
    val lockLeft = rememberVectorPainter(Icons.Default.Lock)
    val lockRight = rememberVectorPainter(Icons.Default.Lock)
    val close = rememberVectorPainter(Icons.Default.Close)
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember { TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 14.sp) }
    val lockLabel = remember(textMeasurer, density) { textMeasurer.measure("锁定", style = labelStyle, maxLines = 1) }
    val continuousLabel = remember(textMeasurer, density) { textMeasurer.measure("连续", style = labelStyle, maxLines = 1) }
    val cancelLabel = remember(textMeasurer, density) { textMeasurer.measure("取消", style = labelStyle, maxLines = 1) }

    val latestAmplitude by rememberUpdatedState(voiceAmplitudeProvider)
    var sampledLevel by remember { mutableFloatStateOf(0f) }
    var wavePhase by remember { mutableFloatStateOf(0f) }
    var showModelLoading by remember { mutableStateOf(false) }
    LaunchedEffect(state.holding, voiceModelLoading) {
        if (state.holding && voiceModelLoading) {
            delay(com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_DEBOUNCE_MS)
            showModelLoading = true
        } else {
            showModelLoading = false
        }
    }
    val activeNotice = if (state.holding) {
        voiceNotice?.takeIf { it.isNotBlank() }
            ?: if (showModelLoading) com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_NOTICE else null
    } else null
    val noticeStyle = remember { TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp, textAlign = TextAlign.Center) }
    LaunchedEffect(state.holding) {
        if (!state.holding) {
            sampledLevel = 0f
            return@LaunchedEffect
        }
        while (true) {
            sampledLevel = latestAmplitude().coerceIn(0f, 1f)
            wavePhase = (wavePhase + 0.35f) % (2f * PI.toFloat())
            delay(60L)
        }
    }
    val smoothLevel by animateFloatAsState(sampledLevel, tween(90), label = "spaceVoiceLevel")
    val scrimAnim by animateFloatAsState(if (state.holding) 1f else 0f, tween(140), label = "spaceVoiceScrim")
    val leftAnim by animateFloatAsState(if (state.lockReady && state.side < 0) 1f else 0f, tween(140), label = "voiceLockLeft")
    val rightAnim by animateFloatAsState(if (state.lockReady && state.side > 0) 1f else 0f, tween(140), label = "voiceLockRight")
    val cancelAnim by animateFloatAsState(if (state.holding && state.cancelShown && state.cancelArmed) 1f else 0f, tween(140), label = "voiceCancelArmed")

    val baseBg = keyboardBg.copy(alpha = 1f)
    val isDark = baseBg.luminance() < 0.5f
    val fg = if (isDark) Color.White else Color(0xFF1A1D21)
    val scrimColor = lerp(baseBg, if (isDark) Color.Black else Color(0xFFE7ECF2), if (isDark) 0.45f else 0.30f)
    val pillBase = surface.copy(alpha = 1f)
    val idleLockFill = lerp(pillBase, accent, if (isDark) 0.16f else 0.11f).copy(alpha = 0.88f)
    val idleCancelFill = lerp(pillBase, SPACE_VOICE_CANCEL_RED, if (isDark) 0.16f else 0.10f).copy(alpha = 0.88f)
    val harmonicAccent = lerp(accent, if (isDark) Color.White else accent, if (isDark) 0.35f else 0f)
    val activeStateColor = lerp(accent, SPACE_VOICE_CANCEL_RED, cancelAnim * 0.9f)

    Box(modifier.onGloballyPositioned { state.host = it.boundsInRoot() }.drawBehind {
        if (scrimAnim <= 0.01f) return@drawBehind
        val layout = state.layout() ?: return@drawBehind
        val origin = state.host.topLeft

        // 1. 键区渐变遮罩：压低上方键帽干扰，底部淡出确保空格上提示字保持清晰。
        drawRect(
            brush = Brush.verticalGradient(
                0f to scrimColor.copy(alpha = 0.82f * scrimAnim),
                0.68f to scrimColor.copy(alpha = 0.72f * scrimAnim),
                1f to scrimColor.copy(alpha = 0.16f * scrimAnim),
            ),
        )

        val leftCenter = layout.left - origin
        val rightCenter = layout.right - origin
        val cancelCenter = Offset((leftCenter.x + rightCenter.x) / 2f, leftCenter.y - 6.dp.toPx())
        val activeEmphasis = maxOf(leftAnim, rightAnim, cancelAnim)

        // 2. 底部呼吸弧穹：随空格区域自然向上微拱，颜色联动当前选中态。
        val domeEdgeY = size.height * 0.90f
        val domeApexY = size.height * 0.68f - 4.dp.toPx() * activeEmphasis
        val domePath = Path().apply {
            moveTo(0f, domeEdgeY)
            quadraticTo(size.width / 2f, domeApexY * 2f - domeEdgeY, size.width, domeEdgeY)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(
            path = domePath,
            color = activeStateColor.copy(alpha = (0.07f + 0.07f * activeEmphasis) * scrimAnim),
        )
        val domeRim = Path().apply {
            moveTo(0f, domeEdgeY)
            quadraticTo(size.width / 2f, domeApexY * 2f - domeEdgeY, size.width, domeEdgeY)
        }
        drawPath(
            path = domeRim,
            color = lerp(activeStateColor, fg, 0.25f).copy(alpha = (0.20f + 0.18f * activeEmphasis) * scrimAnim),
            style = Stroke(width = 1.dp.toPx()),
        )

        // 3. 弧形连接导轨：将三段操作连成统一的拇指指挥带。
        val arcTrack = Path().apply {
            moveTo(leftCenter.x, leftCenter.y)
            quadraticTo(cancelCenter.x, cancelCenter.y - 12.dp.toPx(), rightCenter.x, rightCenter.y)
        }
        drawPath(
            path = arcTrack,
            color = fg.copy(alpha = 0.10f * scrimAnim),
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
        )

        // 4. 三段弧形翼片：自适应间距，防止窄悬浮键盘上互相重叠。
        val spacing = ((rightCenter.x - leftCenter.x) / 2f).coerceAtLeast(metrics.radius * 2f)
        val wingHeight = (metrics.radius * 1.58f).coerceIn(34.dp.toPx(), 46.dp.toPx())
        val maxWingW = metrics.radius * 3.25f
        val wingWidth = minOf(maxWingW, (spacing - 10.dp.toPx()).coerceAtLeast(metrics.radius * 1.8f))
        val centerWingW = minOf(metrics.radius * 2.85f, (spacing - 10.dp.toPx()).coerceAtLeast(metrics.radius * 1.8f))
        val showLabels = wingWidth >= 66.dp.toPx()

        if (state.cancelShown) {
            drawCommandWing(
                center = cancelCenter.copy(y = cancelCenter.y - 4.dp.toPx() * cancelAnim),
                width = centerWingW,
                height = wingHeight,
                rotationDeg = 0f,
                anim = cancelAnim,
                scaleBoost = 0.10f,
                idleFill = idleCancelFill,
                activeColor = SPACE_VOICE_CANCEL_RED,
                fg = fg,
                scrimAlpha = scrimAnim,
                painter = close,
                iconLift = 0f,
                label = if (showLabels) cancelLabel else null,
            )
        }
        drawCommandWing(
            center = leftCenter.copy(y = leftCenter.y - 4.dp.toPx() * leftAnim),
            width = wingWidth,
            height = wingHeight,
            rotationDeg = -10f,
            anim = leftAnim,
            scaleBoost = 0.08f,
            idleFill = idleLockFill,
            activeColor = accent,
            fg = fg,
            scrimAlpha = scrimAnim,
            painter = lockLeft,
            iconLift = SPACE_VOICE_LOCK_ICON_LIFT,
            label = if (showLabels) lockLabel else null,
        )
        drawCommandWing(
            center = rightCenter.copy(y = rightCenter.y - 4.dp.toPx() * rightAnim),
            width = wingWidth,
            height = wingHeight,
            rotationDeg = 10f,
            anim = rightAnim,
            scaleBoost = 0.08f,
            idleFill = idleLockFill,
            activeColor = accent,
            fg = fg,
            scrimAlpha = scrimAnim,
            painter = lockRight,
            iconLift = SPACE_VOICE_LOCK_ICON_LIFT,
            label = if (showLabels) continuousLabel else null,
        )

        // 5. 对称胶囊拾频波纹（有顶部语音弹出提示时直接由提示取代，避免双重提示并保持视线集中）。
        val wingBottomY = maxOf(leftCenter.y, cancelCenter.y) + wingHeight / 2f
        val waveSpace = domeApexY - wingBottomY
        if (activeNotice != null && waveSpace >= 16.dp.toPx()) {
            val waveCenterY = (wingBottomY + domeApexY) / 2f
            val maxTextW = (size.width - 52.dp.toPx()).toInt().coerceAtLeast(1)
            val measured = textMeasurer.measure(
                text = activeNotice,
                style = noticeStyle,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                constraints = Constraints(maxWidth = maxTextW),
            )
            val padH = 12.dp.toPx()
            val padV = 5.dp.toPx()
            val pillW = (measured.size.width + padH * 2f).coerceAtMost(size.width - 24.dp.toPx())
            val pillH = measured.size.height + padV * 2f
            val pillLeft = (size.width - pillW) / 2f
            val pillTop = waveCenterY - pillH / 2f
            val pillColor = lerp(pillBase, fg, if (isDark) 0.14f else 0.08f).copy(alpha = 0.90f * scrimAnim)
            val pillBorder = fg.copy(alpha = 0.16f * scrimAnim)
            drawRoundRect(
                color = pillColor,
                topLeft = Offset(pillLeft, pillTop),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
            )
            drawRoundRect(
                color = pillBorder,
                topLeft = Offset(pillLeft, pillTop),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
                style = Stroke(1.dp.toPx()),
            )
            drawText(
                textLayoutResult = measured,
                color = fg.copy(alpha = scrimAnim),
                topLeft = Offset((size.width - measured.size.width) / 2f, waveCenterY - measured.size.height / 2f),
            )
        } else if (activeNotice == null && waveSpace >= 22.dp.toPx()) {
            val waveCenterY = (wingBottomY + domeApexY) / 2f
            val barWidth = 3.dp.toPx()
            val barGap = 4.dp.toPx()
            val maxBarH = minOf(26.dp.toPx(), waveSpace * 0.72f)
            val minBarH = 4.dp.toPx()
            val totalW = VOICE_WAVE_BAR_COUNT * barWidth + (VOICE_WAVE_BAR_COUNT - 1) * barGap
            val startX = size.width / 2f - totalW / 2f
            val midIdx = (VOICE_WAVE_BAR_COUNT - 1) / 2f
            val waveColor = lerp(accent, SPACE_VOICE_CANCEL_RED, cancelAnim * 0.9f)
            val waveEdgeColor = lerp(harmonicAccent, SPACE_VOICE_CANCEL_RED, cancelAnim * 0.9f)
            for (i in 0 until VOICE_WAVE_BAR_COUNT) {
                val dist = kotlin.math.abs(i - midIdx) / midIdx
                val envelope = (0.35f + 0.65f * cos(dist * PI.toFloat() * 0.5f))
                val ripple = 0.5f + 0.5f * sin(wavePhase - dist * 3.4f)
                val energy = (0.14f + smoothLevel * 0.86f * (0.58f + 0.42f * ripple)) * envelope
                val barH = (minBarH + (maxBarH - minBarH) * energy).coerceIn(minBarH, maxBarH)
                val barColor = lerp(waveColor, waveEdgeColor, dist).copy(alpha = (0.55f + 0.45f * energy) * scrimAnim)
                val x = startX + i * (barWidth + barGap)
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, waveCenterY - barH / 2f),
                    size = Size(barWidth, barH),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
            }
        }
    }) {
        // 测试用：按住说话时保留既有节点标签。
        if (state.holding) Box(Modifier.testTag("space-voice-lock-button"))
        if (state.holding) Box(Modifier.testTag("space-voice-continuous-lock-button"))
        if (state.holding && state.cancelShown) Box(Modifier.testTag("space-voice-cancel-button"))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCommandWing(
    center: Offset,
    width: Float,
    height: Float,
    rotationDeg: Float,
    anim: Float,
    scaleBoost: Float,
    idleFill: Color,
    activeColor: Color,
    fg: Color,
    scrimAlpha: Float,
    painter: VectorPainter,
    iconLift: Float,
    label: TextLayoutResult?,
) {
    val scaleFactor = 1f + scaleBoost * anim
    val corner = CornerRadius(height / 2f, height / 2f)
    val fill = lerp(idleFill, activeColor, anim).copy(alpha = lerp(idleFill, activeColor, anim).alpha * scrimAlpha)
    val borderColor = lerp(fg, activeColor, 0.42f).copy(alpha = 0.24f * (1f - anim) * scrimAlpha)
    val contentTint = lerp(lerp(fg, activeColor, 0.78f), Color.White, anim).copy(alpha = scrimAlpha)
    val glowColor = activeColor.copy(alpha = 0.24f * anim * scrimAlpha)
    val iconSize = (height * 0.46f).coerceIn(15.dp.toPx(), 20.dp.toPx())
    val gap = 4.dp.toPx()

    rotate(degrees = rotationDeg, pivot = center) {
        scale(scaleFactor, pivot = center) {
            if (anim > 0.02f) {
                val glowPad = 4.dp.toPx() * anim
                drawRoundRect(
                    color = glowColor,
                    topLeft = Offset(center.x - width / 2f - glowPad, center.y - height / 2f - glowPad),
                    size = Size(width + glowPad * 2f, height + glowPad * 2f),
                    cornerRadius = CornerRadius(height / 2f + glowPad, height / 2f + glowPad),
                )
            }
            val topLeft = Offset(center.x - width / 2f, center.y - height / 2f)
            drawRoundRect(color = fill, topLeft = topLeft, size = Size(width, height), cornerRadius = corner)
            if (anim < 0.99f) {
                drawRoundRect(
                    color = borderColor,
                    topLeft = topLeft,
                    size = Size(width, height),
                    cornerRadius = corner,
                    style = Stroke(1.dp.toPx()),
                )
            }
            val labelW = label?.size?.width?.toFloat() ?: 0f
            val labelH = label?.size?.height?.toFloat() ?: 0f
            val contentW = if (label != null) iconSize + gap + labelW else iconSize
            val startX = center.x - contentW / 2f
            translate(startX, center.y - iconSize / 2f - iconSize * iconLift) {
                with(painter) {
                    draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(contentTint))
                }
            }
            if (label != null) {
                drawText(
                    textLayoutResult = label,
                    color = contentTint,
                    topLeft = Offset(startX + iconSize + gap, center.y - labelH / 2f),
                )
            }
        }
    }
}
