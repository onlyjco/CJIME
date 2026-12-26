package com.kingzcheung.xime.service

import android.view.inputmethod.InputConnection
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock

/** The end-of-input re-read revises earlier words; it may only replace text still exactly where we put it. */
class StreamingVoiceTextRereadTest {
    private val editor = StringBuilder()
    private val ic: InputConnection = mock {
        on { getTextBeforeCursor(any(), any()) } doAnswer { val n = it.getArgument<Int>(0); editor.substring(maxOf(0, editor.length - n)) }
        on { commitText(anyOrNull(), any()) } doAnswer { editor.append(it.getArgument<CharSequence>(0)); true }
        on { deleteSurroundingText(any(), any()) } doAnswer { val n = it.getArgument<Int>(0); editor.setLength(maxOf(0, editor.length - n)); true }
    }

    @Test fun `untouched dictation is replaced by the re-read text`() {
        val text = StreamingVoiceText()
        text.update(ic, "今天天气不错 我们出去走走吧")
        text.update(ic, "今天天气不错，我们出去走走吧。")
        assertEquals("今天天气不错，我们出去走走吧。", editor.toString())
    }

    @Test fun `text the user already edited is left alone`() {
        val text = StreamingVoiceText()
        text.update(ic, "今天天气不错 我们出去走走吧")
        editor.append("！") // the user typed after the dictation
        text.update(ic, "今天天气不错，我们出去走走吧。")
        assertEquals("今天天气不错 我们出去走走吧！", editor.toString())
    }

    @Test fun `dropping leading sentence after pause merge preserves earlier text`() {
        val text = StreamingVoiceText()
        text.update(ic, "今天天气不错")
        text.update(ic, "今天天气不错，明天去打球")
        assertEquals("今天天气不错，明天去打球", editor.toString())
        // 引擎停顿合并后回吐仅剩后句时，不能把前句删掉。
        text.update(ic, "明天去打球")
        assertEquals("今天天气不错，明天去打球", editor.toString())
        // 后句继续追加/精修时，前句保持原样。
        text.update(ic, "明天去打球吧。")
        assertEquals("今天天气不错，明天去打球吧。", editor.toString())
    }

    @Test fun `stale cursor lag does not falsely freeze dictation or duplicate text`() {
        var returnStaleOnce = false
        var staleSnapshot = ""
        val laggyIc: InputConnection = mock {
            on { getTextBeforeCursor(any(), any()) } doAnswer {
                if (returnStaleOnce) {
                    returnStaleOnce = false
                    staleSnapshot
                } else {
                    val n = it.getArgument<Int>(0)
                    editor.substring(maxOf(0, editor.length - n))
                }
            }
            on { commitText(anyOrNull(), any()) } doAnswer { editor.append(it.getArgument<CharSequence>(0)); true }
            on { deleteSurroundingText(any(), any()) } doAnswer { val n = it.getArgument<Int>(0); editor.setLength(maxOf(0, editor.length - n)); true }
        }
        val text = StreamingVoiceText()
        text.update(laggyIc, "第一句")
        staleSnapshot = editor.toString()
        text.update(laggyIc, "第一句，第二句")
        // 模拟宿主 App 光标滞后一拍：下一帧 getTextBeforeCursor 仍返回上一次内容，不能误判为用户改动而冻结。
        returnStaleOnce = true
        text.update(laggyIc, "第一句，第二句，第三句")
        assertEquals("第一句，第二句，第三句", editor.toString())
    }

    @Test fun `revised frozen prefix still appends newly spoken tail`() {
        val text = StreamingVoiceText()
        text.update(ic, "今天天气很好")
        editor.append("！") // 用户手动插标点，冻结 "今天天气很好"
        text.update(ic, "今天天气不错，我们出发吧")
        assertEquals("今天天气很好！我们出发吧", editor.toString())
    }

    @Test fun `volcengine live frame merge retains definite utterances across sliding window`() {
        val cache = linkedMapOf<Int, String>()
        val frame1 = org.json.JSONObject(
            """{"result":{"text":"你好世界","utterances":[{"start_time":0,"text":"你好世界","definite":true}]}}"""
        )
        assertEquals("你好世界", com.kingzcheung.xime.speech.VolcengineSpeechApi.mergeLiveFrameText(frame1, cache))

        // 停顿续说时服务端窗口滑走，仅下发第二句
        val frame2 = org.json.JSONObject(
            """{"result":{"text":"再见","utterances":[{"start_time":3200,"text":"再见","definite":false}]}}"""
        )
        assertEquals("你好世界再见", com.kingzcheung.xime.speech.VolcengineSpeechApi.mergeLiveFrameText(frame2, cache))

        val frame3 = org.json.JSONObject(
            """{"result":{"text":"再见朋友","utterances":[{"start_time":3200,"text":"再见朋友","definite":true}]}}"""
        )
        assertEquals("你好世界再见朋友", com.kingzcheung.xime.speech.VolcengineSpeechApi.mergeLiveFrameText(frame3, cache))
    }

    @Test fun `revised frozen prefix with dropped punctuation aligns on spoken units without skipping or duplicating`() {
        val cut = StreamingVoiceText.alignRevisedPrefixCut("我看见你，", "我看见你打的字了")
        assertEquals("打的字了", "我看见你打的字了".substring(cut))
        val cutAddedPunct = StreamingVoiceText.alignRevisedPrefixCut("我看见你", "我看见你，打的字了")
        assertEquals("打的字了", "我看见你，打的字了".substring(cutAddedPunct))
    }
}
