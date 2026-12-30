package com.kingzcheung.xime.keyboard

import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 26 键实时按键落点空间模型（Tap Spatial Model 一期，无状态不落盘）。
 *
 * 原则：
 * 1. 按下（down）瞬间按当前键盘卡片坐标系与 [LetterGeometry] 矩形快照计算最多 6 个邻键的量化空间代价（0..100，对应 0.00..1.00 最终对数分），
 *    原始 (x, y) 坐标随手势结束即释放，不落盘、不写学习文件、不入日志。
 * 2. 同一对键 (k0, k') 共享平均键宽 W、平均键高 H 与共享协方差 (σx = 0.34W, σy = 0.35H)，避免宽键引入隐式归一化偏置。
 * 3. 落点越贴近邻键 k'，cost 越接近 0；落点居中或偏离 k' 时，cost 封顶 100（1.00）。
 */
data class TapKeySample(
    val typedKey: Char,
    /** 邻键 -> 量化空间代价 0..100（对应 0.00..1.00 最终对数分惩罚）。 */
    val neighborCosts: Map<Char, Int>,
    /** 相对物理键帽几何中心的归一化偏移（单位：键宽/键高），供长期指腹偏移校准使用。 */
    val rawDxRatio: Float = 0f,
    val rawDyRatio: Float = 0f,
    val hasRawOffset: Boolean = false,
    val bucket: String = "p",
)

object TapSpatialModel {
    const val PROTOCOL_VERSION = "v1"
    const val MAX_QUANTIZED_COST = 100
    private const val SIGMA_X_RATIO = 0.34
    private const val SIGMA_Y_RATIO = 0.35
    private const val SCORE_SCALE = 0.30
    private const val MAX_COST = 1.00
    private const val NEIGHBOR_RADIUS = 1.3f
    private const val MAX_NEIGHBORS = 6
    private const val MAX_SERIALIZED_POSITIONS = 48
    /** 略微放宽键帽矩形外缘（15%），过滤边缘扩展触区（startInset/endInset）上的合法点击。 */
    private const val BOUNDS_TOLERANCE_RATIO = 0.15f

    /**
     * 按键盘卡片坐标下的按下点 (tapX, tapY) 与字母键矩形快照，计算该次点按的邻键空间代价表。
     * 任一校验不通过（非 a-z、缺布局、非有限浮点、明显超出本键登记矩形）返回 null（安全回退无空间分）。
     */
    fun computeSample(
        typedKey: Char,
        tapX: Float,
        tapY: Float,
        layout: Map<Char, LetterKeyRect>,
        personalOffsets: Map<Char, Pair<Float, Float>> = emptyMap(),
        bucket: String = "p",
    ): TapKeySample? {
        val key = typedKey.lowercaseChar()
        if (key !in 'a'..'z' || !tapX.isFinite() || !tapY.isFinite()) return null
        val rect0 = layout[key] ?: return null
        if (!isValidRect(rect0)) return null
        val tolX = rect0.width * BOUNDS_TOLERANCE_RATIO
        val tolY = rect0.height * BOUNDS_TOLERANCE_RATIO
        if (tapX < rect0.x - tolX || tapX > rect0.x + rect0.width + tolX ||
            tapY < rect0.y - tolY || tapY > rect0.y + rect0.height + tolY) {
            return null
        }

        val geomCx0 = rect0.x + rect0.width * 0.5f
        val geomCy0 = rect0.y + rect0.height * 0.5f
        val rawDxRatio = ((tapX - geomCx0) / rect0.width).coerceIn(-0.55f, 0.55f)
        val rawDyRatio = ((tapY - geomCy0) / rect0.height).coerceIn(-0.55f, 0.55f)

        val off0 = personalOffsets[key]
        val cx0 = geomCx0 + (off0?.first?.coerceIn(-0.25f, 0.25f) ?: 0f) * rect0.width
        val cy0 = geomCy0 + (off0?.second?.coerceIn(-0.25f, 0.25f) ?: 0f) * rect0.height
        val candidates = ArrayList<Pair<Char, Float>>(8)
        for ((other, rectB) in layout) {
            if (other == key || other !in 'a'..'z' || !isValidRect(rectB)) continue
            val avgW = (rect0.width + rectB.width) * 0.5f
            val avgH = (rect0.height + rectB.height) * 0.5f
            val geomCxB = rectB.x + rectB.width * 0.5f
            val geomCyB = rectB.y + rectB.height * 0.5f
            val normDist = hypot((geomCxB - geomCx0) / avgW, (geomCyB - geomCy0) / avgH)
            if (normDist in 0.01f..NEIGHBOR_RADIUS) {
                candidates.add(other to normDist)
            }
        }
        if (candidates.isEmpty()) return null
        candidates.sortWith(compareBy({ it.second }, { it.first }))

        val costs = LinkedHashMap<Char, Int>(MAX_NEIGHBORS)
        val count = minOf(MAX_NEIGHBORS, candidates.size)
        for (i in 0 until count) {
            val other = candidates[i].first
            val rectB = layout.getValue(other)
            val avgW = (rect0.width + rectB.width) * 0.5
            val avgH = (rect0.height + rectB.height) * 0.5
            val sigmaX = SIGMA_X_RATIO * avgW
            val sigmaY = SIGMA_Y_RATIO * avgH
            val offB = personalOffsets[other]
            val cxB = rectB.x + rectB.width * (0.5 + (offB?.first?.coerceIn(-0.25f, 0.25f) ?: 0f).toDouble())
            val cyB = rectB.y + rectB.height * (0.5 + (offB?.second?.coerceIn(-0.25f, 0.25f) ?: 0f).toDouble())

            val dx0 = (tapX.toDouble() - cx0.toDouble()) / sigmaX
            val dy0 = (tapY.toDouble() - cy0.toDouble()) / sigmaY
            val d2Self = dx0 * dx0 + dy0 * dy0

            val dxB = (tapX.toDouble() - cxB) / sigmaX
            val dyB = (tapY.toDouble() - cyB) / sigmaY
            val d2Neighbor = dxB * dxB + dyB * dyB

            val rawCost = SCORE_SCALE * (d2Neighbor - d2Self) * 0.5
            val clamped = rawCost.coerceIn(0.0, MAX_COST)
            val quantized = (clamped * MAX_QUANTIZED_COST).roundToInt().coerceIn(0, MAX_QUANTIZED_COST)
            costs[other] = quantized
        }
        return TapKeySample(
            typedKey = key,
            neighborCosts = costs,
            rawDxRatio = rawDxRatio,
            rawDyRatio = rawDyRatio,
            hasRawOffset = true,
            bucket = bucket,
        )
    }

    private fun isValidRect(rect: LetterKeyRect): Boolean =
        rect.x.isFinite() && rect.y.isFinite() &&
            rect.width.isFinite() && rect.height.isFinite() &&
            rect.width > 0f && rect.height > 0f

    internal fun serialize(rawInput: String, slots: List<TapKeySample?>): String {
        if (rawInput.isEmpty() || rawInput.length != slots.size || rawInput.length > MAX_SERIALIZED_POSITIONS) {
            return ""
        }
        // 协议字段以 '|' 分隔，rawInput 不得包含 '|' 或换行。
        if ('|' in rawInput || '\n' in rawInput || '\r' in rawInput) return ""
        val entries = StringBuilder()
        var anyEntry = false
        for (pos in slots.indices) {
            val sample = slots[pos] ?: continue
            if (rawInput[pos].lowercaseChar() != sample.typedKey || sample.neighborCosts.isEmpty()) continue
            if (anyEntry) entries.append(';')
            entries.append(pos).append(':')
            var firstEdge = true
            for ((neighbor, cost) in sample.neighborCosts) {
                if (!firstEdge) entries.append(',')
                entries.append(neighbor).append('=').append(cost.coerceIn(0, MAX_QUANTIZED_COST))
                firstEdge = false
            }
            anyEntry = true
        }
        if (!anyEntry) return ""
        return "$PROTOCOL_VERSION|$rawInput|$entries"
    }
}

/**
 * 与 Rime 当前 raw input 严格按字节位对齐的逐键空间缓冲（仅在按键串行线程读写）。
 *
 * 对齐原则：
 * - 只接受可按原始字节证明的单步追加/末尾删除；
 * - 显式分词符 `'`、滑行追加、实体键等无触点字节留空槽（null）；
 * - 任何无法按字节证明的替换、等长改写或光标中间编辑，直接清空对应样本，绝不张冠李戴。
 */
class TapSpatialBuffer {
    private var rawInput: String = ""
    private val slots = ArrayList<TapKeySample?>()

    fun clear() {
        rawInput = ""
        slots.clear()
    }

    fun currentRawInput(): String = rawInput

    fun slotAt(index: Int): TapKeySample? = slots.getOrNull(index)

    /** 导出当前与 rawInput 字节严格对齐的有效触点样本，供确认上屏后更新本机长期指腹偏移。 */
    fun snapshotRawSamples(): List<TapKeySample> =
        slots.mapIndexedNotNull { idx, sample ->
            if (sample != null && sample.hasRawOffset && idx < rawInput.length &&
                rawInput[idx].lowercaseChar() == sample.typedKey) sample else null
        }

    /**
     * 只读预览：在不修改 [rawInput]/[slots] 的前提下，预测按当前引擎输入 [currentInput] 追加 [ch] 后的空间协议串。
     * 供按下预计算（key speculation）与抬手 `prepareForAppend` 生成逐字节一致的编码串。
     */
    fun previewForAppend(currentInput: String, ch: Char, sample: TapKeySample?): String {
        val nextSlots = alignSlots(currentInput, rawInput, slots)
        val validSample = sample?.takeIf { it.typedKey == ch.lowercaseChar() }
        nextSlots.add(validSample)
        return TapSpatialModel.serialize(currentInput + ch, nextSlots)
    }

    /**
     * 在 `process_key` 之前调用：基于当前引擎确认过的 [currentInput] 预测追加 [ch] 后的 raw input，
     * 返回应写入 Rime `_cyime_tap_spatial` 的协议串。
     * 若 [currentInput] 与上次记录不一致，先按可验证前缀对齐，避免旧样本错位。
     */
    fun prepareForAppend(currentInput: String, ch: Char, sample: TapKeySample?): String {
        reconcile(currentInput)
        val validSample = sample?.takeIf { it.typedKey == ch.lowercaseChar() }
        rawInput += ch
        slots.add(validSample)
        return serialize()
    }

    /**
     * 在 `process_key` 之前调用（用于退格）：预测删除末尾 1 字节后的协议串，使退格引发的候选重排立刻生效。
     */
    fun prepareForBackspace(currentInput: String): String {
        reconcile(currentInput)
        if (rawInput.isNotEmpty()) {
            rawInput = rawInput.dropLast(1)
            slots.removeAt(slots.lastIndex)
        }
        return serialize()
    }

    /**
     * 按引擎返回的真实 [actualInput] 对齐缓冲：
     * - 空串 -> 清空；
     * - 完全相同 -> 保持；
     * - 末尾删短 -> 裁剪末尾；
     * - 末尾追加 -> 新字节补 null（无样本）；
     * - 其他任何改写（等长替换、中间插入、整串重设）-> 全部置空，只保留长度结构。
     */
    private fun alignSlots(target: String, baseRaw: String, baseSlots: List<TapKeySample?>): ArrayList<TapKeySample?> {
        if (target.isEmpty()) return ArrayList()
        if (target == baseRaw) return ArrayList(baseSlots)
        return when {
            baseRaw.startsWith(target) -> ArrayList(baseSlots.subList(0, target.length))
            target.startsWith(baseRaw) -> ArrayList<TapKeySample?>(target.length).apply {
                addAll(baseSlots)
                repeat(target.length - baseRaw.length) { add(null) }
            }
            else -> ArrayList<TapKeySample?>(target.length).apply {
                repeat(target.length) { add(null) }
            }
        }
    }

    fun reconcile(actualInput: String): String {
        if (actualInput.isEmpty()) {
            clear()
            return ""
        }
        if (actualInput == rawInput) {
            return serialize()
        }
        val aligned = alignSlots(actualInput, rawInput, slots)
        rawInput = actualInput
        slots.clear()
        slots.addAll(aligned)
        return serialize()
    }

    fun serialize(): String = TapSpatialModel.serialize(rawInput, slots)
}

/**
 * 主线程同步点按样本桥：在手势触发 `onTap` 的同步调用栈内把本次按下计算的 [TapKeySample] 交给 [ImeKeyRouter]，
 * 调用返回即在 `finally` 中恢复旧值，不跨帧、不跨指污染，且不影响滑行/长按/跨键滑点/实体键。
 */
object TapSpatialBridge {
    private val pending = ThreadLocal<TapKeySample?>()

    fun <T> withPendingSample(sample: TapKeySample?, block: () -> T): T {
        val previous = pending.get()
        pending.set(sample)
        return try {
            block()
        } finally {
            pending.set(previous)
        }
    }

    /** 只读窥探当前同步调用栈上的按下点样本，不消费（供按下预计算读取）。 */
    fun peekPendingSample(): TapKeySample? = pending.get()

    fun consumePendingSample(): TapKeySample? {
        val sample = pending.get()
        if (sample != null) pending.set(null)
        return sample
    }
}
