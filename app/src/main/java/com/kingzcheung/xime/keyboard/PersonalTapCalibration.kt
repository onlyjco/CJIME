package com.kingzcheung.xime.keyboard

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.abs
import kotlin.math.max

/**
 * 26 键点按长期指腹落点偏移校准（严格保存在本机 [filesDir]，不上传网络）：
 * - 仅从用户真正确认上屏的 26 键点按样本中学习每颗字母键的稳定系统偏斜（EMA 渐进更新）；
 * - 拒绝极端边缘误触样本（|dx| > 0.38 或 |dy| > 0.38），防止偶发错按把键心拉偏；
 * - 触屏按下瞬间通过无锁不可变快照 [snapshotOffsets] 读取偏移，零磁盘 IO、零主线程阻塞。
 */
object PersonalTapCalibration {
    const val OFFSETS_FILE = "personal_tap_offsets.tsv"
    private const val MAX_OFFSET_RATIO = 0.25f
    private const val MAX_SAMPLE_RATIO = 0.38f
    private const val MIN_ACTIVE_COUNT = 5
    private const val EMA_ALPHA = 0.03f

    data class KeyOffset(val dx: Float, val dy: Float, val count: Int)
    data class Stats(val calibratedKeys: Int, val totalSamples: Int)

    @Volatile private var loadedDir: String? = null
    @Volatile private var publishedOffsets: Map<String, Map<Char, Pair<Float, Float>>> = emptyMap()
    private val offsets = HashMap<String, HashMap<Char, KeyOffset>>()

    /** 无锁快速读取某方向桶的已生效偏移（单位：键宽/键高比例），供触屏按下路径零开销调用。 */
    fun snapshotOffsets(bucket: String): Map<Char, Pair<Float, Float>> =
        publishedOffsets[bucket].orEmpty()

    @Synchronized
    fun ensureLoaded(dir: File) {
        val path = dir.absolutePath
        if (loadedDir == path) return
        loadedDir = path
        offsets.clear()
        loadLocked(File(dir, OFFSETS_FILE))
        rebuildPublishedLocked()
    }

    @Synchronized
    fun reload(dir: File) {
        loadedDir = null
        ensureLoaded(dir)
    }

    @Synchronized
    fun clear(dir: File) {
        loadedDir = dir.absolutePath
        offsets.clear()
        publishedOffsets = emptyMap()
        File(dir, OFFSETS_FILE).delete()
    }

    @Synchronized
    fun stats(dir: File): Stats {
        ensureLoaded(dir)
        var keys = 0
        var total = 0
        for (bucketMap in offsets.values) {
            for (entry in bucketMap.values) {
                if (entry.count >= MIN_ACTIVE_COUNT) keys++
                total += entry.count
            }
        }
        return Stats(keys, total)
    }

    @Synchronized
    fun recordConfirmedTaps(dir: File, samples: List<TapKeySample>): Boolean {
        if (samples.isEmpty()) return false
        ensureLoaded(dir)
        var changed = false
        for (sample in samples) {
            if (!sample.hasRawOffset) continue
            val ch = sample.typedKey.lowercaseChar()
            if (ch !in 'a'..'z') continue
            val dx = sample.rawDxRatio
            val dy = sample.rawDyRatio
            if (!dx.isFinite() || !dy.isFinite()) continue
            // 仅吸收键帽中部的稳定落点，过滤贴近邻键的误触边缘样本。
            if (abs(dx) > MAX_SAMPLE_RATIO || abs(dy) > MAX_SAMPLE_RATIO) continue
            val bucket = sample.bucket.ifBlank { "p" }
            val bucketMap = offsets.getOrPut(bucket) { HashMap() }
            val old = bucketMap[ch]
            val prevCount = old?.count ?: 0
            val alpha = max(EMA_ALPHA, 1f / (prevCount + 8f))
            val nextDx = if (old == null) (dx * alpha).coerceIn(-MAX_OFFSET_RATIO, MAX_OFFSET_RATIO)
            else (old.dx * (1f - alpha) + dx * alpha).coerceIn(-MAX_OFFSET_RATIO, MAX_OFFSET_RATIO)
            val nextDy = if (old == null) (dy * alpha).coerceIn(-MAX_OFFSET_RATIO, MAX_OFFSET_RATIO)
            else (old.dy * (1f - alpha) + dy * alpha).coerceIn(-MAX_OFFSET_RATIO, MAX_OFFSET_RATIO)
            bucketMap[ch] = KeyOffset(nextDx, nextDy, prevCount + 1)
            changed = true
        }
        if (changed) {
            rebuildPublishedLocked()
            saveLocked(File(dir, OFFSETS_FILE))
        }
        return changed
    }

    @Synchronized
    fun reportLines(dir: File, limit: Int = 8): List<String> {
        ensureLoaded(dir)
        return offsets.entries.flatMap { (bucket, map) ->
            map.entries.filter { it.value.count >= MIN_ACTIVE_COUNT }.map { Triple(bucket, it.key, it.value) }
        }.sortedByDescending { it.third.count }.take(limit).map { (bucket, ch, off) ->
            val bName = when (bucket) {
                "l" -> "横"
                "l_cw" -> "横(自定宽)"
                "p_cw" -> "竖(自定宽)"
                else -> "竖"
            }
            val dirX = if (abs(off.dx) < 0.01f) "居中" else if (off.dx > 0f) "偏右${"%.2f".format(off.dx)}" else "偏左${"%.2f".format(-off.dx)}"
            val dirY = if (abs(off.dy) < 0.01f) "居中" else if (off.dy > 0f) "偏下${"%.2f".format(off.dy)}" else "偏上${"%.2f".format(-off.dy)}"
            "[$bName] '$ch': $dirX, $dirY (${off.count}次)"
        }
    }

    private fun rebuildPublishedLocked() {
        val next = HashMap<String, Map<Char, Pair<Float, Float>>>(offsets.size)
        for ((bucket, map) in offsets) {
            val active = HashMap<Char, Pair<Float, Float>>()
            for ((ch, off) in map) {
                if (off.count >= MIN_ACTIVE_COUNT) {
                    active[ch] = off.dx to off.dy
                }
            }
            if (active.isNotEmpty()) next[bucket] = active
        }
        publishedOffsets = next
    }

    private fun loadLocked(file: File) {
        if (!file.isFile) return
        runCatching {
            file.forEachLine(Charsets.UTF_8) { line ->
                val parts = line.split('\t')
                if (parts.size < 5) return@forEachLine
                val bucket = parts[0].trim()
                val ch = parts[1].singleOrNull()?.lowercaseChar() ?: return@forEachLine
                if (ch !in 'a'..'z' || bucket.isEmpty()) return@forEachLine
                val dx = parts[2].toFloatOrNull()?.takeIf { it.isFinite() } ?: return@forEachLine
                val dy = parts[3].toFloatOrNull()?.takeIf { it.isFinite() } ?: return@forEachLine
                val count = parts[4].toIntOrNull()?.coerceAtLeast(1) ?: 1
                offsets.getOrPut(bucket) { HashMap() }[ch] = KeyOffset(
                    dx.coerceIn(-MAX_OFFSET_RATIO, MAX_OFFSET_RATIO),
                    dy.coerceIn(-MAX_OFFSET_RATIO, MAX_OFFSET_RATIO),
                    count,
                )
            }
        }
    }

    private fun saveLocked(file: File) {
        runCatching {
            file.parentFile?.mkdirs()
            val text = buildString {
                for ((bucket, map) in offsets) {
                    for ((ch, off) in map) {
                        append(bucket).append('\t')
                            .append(ch).append('\t')
                            .append(off.dx).append('\t')
                            .append(off.dy).append('\t')
                            .append(off.count).append('\n')
                    }
                }
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(text, Charsets.UTF_8)
            try {
                Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                if (!tmp.renameTo(file)) {
                    file.delete()
                    if (!tmp.renameTo(file)) tmp.delete()
                }
            }
        }
    }
}
