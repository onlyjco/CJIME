package com.kingzcheung.xime.service

import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/**
 * 宿主丢失组合区时的判定结果：
 * - [NotLost]：组合区仍在或未确认过组合区；
 * - [Stale]：onUpdateSelection 属于延迟旧回调，保留标记继续等最新状态；
 * - [Restored]：宿主虽清掉组合区，但原编码仍在原位且光标为折叠态，已原地重新标回组合区；
 * - [Detached]：宿主已真实清掉组合区且无法原地恢复（如用户框选了一段编码、光标移出编码、文本已变或
 *   setComposingRegion 失败），调用方必须立刻结束引擎组字，避免后续 setComposingText 把整段编码插回正文。
 */
internal sealed interface InlineLostSpanResult {
    data object NotLost : InlineLostSpanResult
    data object Stale : InlineLostSpanResult
    data class Restored(val region: DetachedComposition) : InlineLostSpanResult
    data object Detached : InlineLostSpanResult
}

internal fun InlineCompositionTracker.inspectAndRestoreLostSpan(
    connection: InputConnection?, selection: Int, selectionEnd: Int, composingStart: Int, composingEnd: Int,
): InlineLostSpanResult {
    if (!hasLostSpan(composingStart, composingEnd)) return InlineLostSpanResult.NotLost
    val ic = connection ?: return InlineLostSpanResult.NotLost
    val code = text ?: return InlineLostSpanResult.NotLost
    return try {
        val value = ic.readSurroundingWindow(code.length, code.length, 0)?.takeIf { it.startOffset >= 0 }
            ?: ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 2 * code.length + 2 }, 0)
            ?: return InlineLostSpanResult.NotLost
        val liveStart = value.startOffset + value.selectionStart
        val liveEnd = value.startOffset + value.selectionEnd
        val reportedFrom = minOf(selection, selectionEnd)
        val reportedTo = maxOf(selection, selectionEnd)
        val liveFrom = minOf(liveStart, liveEnd)
        val liveTo = maxOf(liveStart, liveEnd)
        if (liveFrom != reportedFrom || liveTo != reportedTo) return InlineLostSpanResult.Stale
        clearHostReportedSpan()
        val region = DetachedComposition(start, start + code.length)
        if (selection != selectionEnd || selection !in region.start..region.end) {
            return InlineLostSpanResult.Detached
        }
        if (locateFrozenCompositionAt(code, region.start, value.text, value.startOffset) != region) {
            return InlineLostSpanResult.Detached
        }
        if (ic.setComposingRegion(region.start, region.end)) {
            InlineLostSpanResult.Restored(region)
        } else {
            InlineLostSpanResult.Detached
        }
    } catch (_: RuntimeException) {
        InlineLostSpanResult.NotLost
    }
}

/** Reattach only the exact preedit that this editor previously acknowledged at this position. */
internal fun InlineCompositionTracker.restoreLostSpan(
    connection: InputConnection?, selection: Int, selectionEnd: Int, composingStart: Int, composingEnd: Int,
): DetachedComposition? = (inspectAndRestoreLostSpan(connection, selection, selectionEnd, composingStart, composingEnd)
    as? InlineLostSpanResult.Restored)?.region
