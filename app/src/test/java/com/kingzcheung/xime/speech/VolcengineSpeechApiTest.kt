package com.kingzcheung.xime.speech

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/** 火山引擎(豆包)语音识别：地址识别、鉴权头、二进制帧的编码和解析。服务器帧按官方帧格式用 Python 生成。 */
class VolcengineSpeechApiTest {
    private val api = VolcengineSpeechApi

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test fun `火山引擎地址按 wss 或域名认出来，其他接口不受影响`() {
        assertTrue(api.isVolcengine("wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async"))
        assertTrue(api.isVolcengine("https://openspeech.bytedance.com/api/v3/auc/bigmodel/recognize/flash"))
        assertTrue(api.isVolcengine("openspeech.bytedance.com"))
        assertTrue(api.isVolcengine("ws://192.168.1.2:8080/asr"))
        assertFalse(api.isVolcengine("https://api.openai.com/v1"))
        assertFalse(api.isVolcengine("https://tokenhub.tencentmaas.com/v1/wand/asrproxy/sync_transcribe"))
    }

    @Test fun `地址原样用，https 换成 wss，只填域名补流式输入接口，极速版用 https`() {
        val async = "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async"
        assertEquals(async, api.endpoint("$async/"))
        assertEquals(async, OnlineSpeechApi.endpoint(async))
        assertEquals("wss://openspeech.bytedance.com/api/v3/sauc/bigmodel", api.endpoint("https://openspeech.bytedance.com/api/v3/sauc/bigmodel"))
        assertEquals("wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_nostream", api.endpoint("openspeech.bytedance.com"))
        assertEquals("wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_nostream", api.endpoint("https://openspeech.bytedance.com/"))
        assertEquals("https://openspeech.bytedance.com/api/v3/auc/bigmodel/recognize/flash",
            api.endpoint("openspeech.bytedance.com/api/v3/auc/bigmodel/recognize/flash"))
    }

    @Test fun `模型一栏是资源 ID，没填或还是 whisper-1 时用默认资源`() {
        val stream = "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel"
        assertEquals("volc.bigasr.sauc.duration", api.resourceId(" volc.bigasr.sauc.duration ", stream))
        assertEquals("volc.seedasr.sauc.duration", api.resourceId("whisper-1", stream))
        assertEquals("volc.bigasr.auc_turbo", api.resourceId("", "https://openspeech.bytedance.com/api/v3/auc/bigmodel/recognize/flash"))
    }

    @Test fun `只填密钥走新版 API Key，填了 App ID 走旧版 App Key 加 Access Key`() {
        val modern = api.headers("", " key ", "volc.seedasr.sauc.duration", "rid")
        assertEquals("key", modern["X-Api-Key"])
        assertNull(modern["X-Api-App-Key"]); assertNull(modern["X-Api-Access-Key"])
        assertEquals("volc.seedasr.sauc.duration", modern["X-Api-Resource-Id"])
        assertEquals("rid", modern["X-Api-Request-Id"]); assertEquals("rid", modern["X-Api-Connect-Id"])

        val legacy = api.headers("1234567890", "token", "volc.bigasr.sauc.duration", "rid")
        assertEquals("1234567890", legacy["X-Api-App-Key"])
        assertEquals("token", legacy["X-Api-Access-Key"])
        assertNull(legacy["X-Api-Key"])
    }

    @Test fun `请求参数帧：帧头 11 10 11 00，大端长度，gzip 的 JSON`() {
        val frame = api.encodeFullClientRequest(api.requestJson())
        assertArrayEquals(byteArrayOf(0x11, 0x10, 0x11, 0x00), frame.copyOfRange(0, 4))
        val size = ByteBuffer.wrap(frame, 4, 4).int
        assertEquals(frame.size - 8, size)
        val json = JSONObject(String(api.gunzip(frame.copyOfRange(8, frame.size)), Charsets.UTF_8))
        val audio = json.getJSONObject("audio")
        assertEquals("pcm", audio.getString("format")); assertEquals(16000, audio.getInt("rate"))
        assertEquals(16, audio.getInt("bits")); assertEquals(1, audio.getInt("channel"))
        assertEquals("bigmodel", json.getJSONObject("request").getString("model_name"))
        assertTrue(json.getJSONObject("request").getBoolean("enable_punc"))
    }

    @Test fun `音频帧 200 ms 一包，只有最后一包带结束标记，拼回来和原录音一样`() {
        val pcm = ByteArray(api.PACKET_BYTES * 2 + 100) { (it % 251).toByte() }
        val packets = api.encodeAudioPackets(pcm)
        assertEquals(3, packets.size)
        packets.forEachIndexed { i, p ->
            assertEquals(0x11.toByte(), p[0])
            assertEquals(if (i == 2) 0x22.toByte() else 0x20.toByte(), p[1])   // 音频帧；最后一包标志 0b0010
            assertEquals(0x01.toByte(), p[2])                                      // 不序列化，gzip
            assertEquals(p.size - 8, ByteBuffer.wrap(p, 4, 4).int)
        }
        val joined = packets.flatMap { api.gunzip(it.copyOfRange(8, it.size)).toList() }.toByteArray()
        assertArrayEquals(pcm, joined)
        assertEquals(api.PACKET_BYTES, api.gunzip(packets[0].copyOfRange(8, packets[0].size)).size)
        // 空录音也发一个结束包，服务器才会收尾。
        assertEquals(0x22.toByte(), api.encodeAudioPackets(ByteArray(0)).single()[1])
    }

    @Test fun `解析带序号的中间结果`() {
        val frame = api.parse(hex("11911100000000010000004e1f8b08000000000002ffab564a2c4dc9cc8fcfcc4bcb57b252a8564a292d4a2cc9cccf03720c0d0c0c6a7514948a528b4b734ac0b225a9152086d293bd0b9e2eddab545b0b00cc211a1c40000000"))
        assertEquals(api.FULL_SERVER_RESPONSE, frame.type)
        assertFalse(frame.last)
        assertEquals(1, frame.sequence)
        assertEquals("你好", api.resultText(frame.json))
    }

    @Test fun `解析最后一条结果：负序号带结束标记，text 为空时拼 utterances`() {
        val frame = api.parse(hex("11931100fffffffd000000681f8b08000000000002ffab562a4a2d2ecd2951b252a8562a49ad003194947414944a4b4a528b12f392538b8122d108b927bbbb9e2e590944cf364c01a94b494dcbcccb2c4905ca951495a6d6ea2099f3745fc7d3a57b1f37346153185b5b0b00915463bf7d000000"))
        assertTrue(frame.last)
        assertEquals(-3, frame.sequence)
        // result.text 是空的：把 utterances 的句子拼起来。
        assertEquals("今天天气很好。", api.resultText(frame.json))
        assertEquals("", api.resultText(JSONObject("""{"result":{"text":""}}""")))
        assertNull(api.resultText(JSONObject("""{"audio_info":{"duration":0}}""")))
    }

    @Test fun `解析错误帧：错误码和接口原因`() {
        val frame = api.parse(hex("11f0100002aea541000000207b226572726f72223a2022696e76616c6964207265736f75726365206964227d"))
        assertEquals(api.SERVER_ERROR, frame.type)
        assertEquals(45000001L, frame.code)
        assertEquals("invalid resource id", frame.json?.optString("error"))
        assertEquals("请求参数不对(45000001)：invalid resource id", api.errorText(frame.code, "invalid resource id"))
        assertEquals("服务器出错(55000000)", api.errorText(55000000L, null))
    }

    @Test fun `二遍定稿和分句窗口只对 bigmodel_async 生效，flash 和非官方地址绝不附带个人上下文`() {
        val asyncUrl = "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async"
        val asyncOpts = api.optionsForEndpoint(
            url = asyncUrl,
            enableDdc = true,
            hotwords = listOf("CJIME", "首道双拼"),
            dialogContext = "正在讨论首道双拼的语音体验",
        )
        val asyncReq = api.requestJson(asyncOpts).getJSONObject("request")
        assertTrue(asyncReq.getBoolean("enable_nonstream"))
        assertTrue(asyncReq.getBoolean("enable_ddc"))
        assertTrue(asyncReq.getBoolean("show_utterances"))
        assertEquals(5000, asyncReq.getInt("end_window_size"))
        // corpus.context 必须是二次序列化后的 JSON 字符串，内层 hotwords + dialog_ctx。
        val ctxStr = asyncReq.getJSONObject("corpus").getString("context")
        val ctxJson = JSONObject(ctxStr)
        assertEquals("CJIME", ctxJson.getJSONArray("hotwords").getJSONObject(0).getString("word"))
        assertEquals("首道双拼", ctxJson.getJSONArray("hotwords").getJSONObject(1).getString("word"))
        assertEquals("dialog_ctx", ctxJson.getString("context_type"))
        assertEquals("正在讨论首道双拼的语音体验", ctxJson.getJSONArray("context_data").getJSONObject(0).getString("text"))

        // 旧端点 /bigmodel 与 nostream 不传 enable_nonstream 与 end_window_size。
        val legacyReq = api.requestJson(
            api.optionsForEndpoint("wss://openspeech.bytedance.com/api/v3/sauc/bigmodel", enableDdc = true)
        ).getJSONObject("request")
        assertFalse(legacyReq.has("enable_nonstream"))
        assertFalse(legacyReq.has("end_window_size"))
        assertTrue(legacyReq.getBoolean("enable_ddc"))

        // 极速版 flash 不传 enable_nonstream / enable_ddc / corpus。
        val flashReq = api.requestJson(
            api.optionsForEndpoint(
                "https://openspeech.bytedance.com/api/v3/auc/bigmodel/recognize/flash",
                enableDdc = true,
                hotwords = listOf("CJIME"),
                dialogContext = "测试",
            )
        ).getJSONObject("request")
        assertFalse(flashReq.has("enable_nonstream"))
        assertFalse(flashReq.has("enable_ddc"))
        assertFalse(flashReq.has("corpus"))

        // 非官方自定义 WebSocket 地址绝不附带个人热词与前文。
        val customReq = api.requestJson(
            api.optionsForEndpoint(
                "ws://192.168.1.9:8080/api/v3/sauc/bigmodel_async",
                enableDdc = true,
                hotwords = listOf("CJIME"),
                dialogContext = "私密前文",
            )
        ).getJSONObject("request")
        assertTrue(customReq.getBoolean("enable_nonstream"))
        assertFalse(customReq.has("corpus"))
    }

    @Test fun `个人热词按优先级去重限流，无痕或敏感会话返回空`() {
        val tmpDir = java.nio.file.Files.createTempDirectory("volc_ctx_test").toFile()
        try {
            java.io.File(tmpDir, "cyime_en_memory.txt").writeText("Rime\nCJIME\nGemini\n", Charsets.UTF_8)
            java.io.File(tmpDir, "cyime_zh_word_freq.txt").writeText("我们\t99\n首道双拼\t15\n额度\t8\n小众词\t1\n", Charsets.UTF_8)

            // 无痕或敏感会话强制清空。
            val priv = OnlineSpeechApi.buildVolcengineContext(
                rimeUserDir = tmpDir,
                voiceCorrectionRules = "手到双拼=首道双拼",
                textBeforeCursor = "这是一段敏感前文",
                useHotwords = true,
                useDialogContext = true,
                privateSession = true,
            )
            assertTrue(priv.first.isEmpty())
            assertEquals("", priv.second)

            // 正常会话：纠错词正确侧优先，其次最新英文记忆，其次高词频中文词（过滤停用词「我们」和频次 < 2 的词）。
            val (words, dialog) = OnlineSpeechApi.buildVolcengineContext(
                rimeUserDir = tmpDir,
                voiceCorrectionRules = "手到双拼=首道双拼\ncjim = CJIME",
                textBeforeCursor = "上一行旧内容\n正在测试首道双拼的语音输入效果",
                useHotwords = true,
                useDialogContext = true,
                privateSession = false,
            )
            assertEquals(listOf("首道双拼", "CJIME", "Gemini", "Rime", "额度"), words)
            assertEquals("正在测试首道双拼的语音输入效果", dialog)

            // 光标前文按 64 码点截断尾部，只取最后一行。
            val longLine = "甲".repeat(80)
            assertEquals(64, OnlineSpeechApi.extractDialogContext(longLine).codePointCount(0, 64))

            // 离线采集不受在线 16 词/72 token 限制，且签名会随个人词库文件变化而失效。
            val enFile = java.io.File(tmpDir, "cyime_en_memory.txt")
            enFile.writeText((1..30).joinToString("\n") { "Term$it" } + "\n", Charsets.UTF_8)
            val offline = OnlineSpeechApi.collectPersonalHotwords(tmpDir, "", maxCount = 64)
            assertEquals(30 + 2, offline.size)
            val sigBefore = OnlineSpeechApi.personalHotwordSourceSignature(tmpDir, "", privateSession = false)
            enFile.appendText("ExtraTerm\n", Charsets.UTF_8)
            val sigAfter = OnlineSpeechApi.personalHotwordSourceSignature(tmpDir, "", privateSession = false)
            assertTrue(sigBefore != sigAfter)
            assertEquals("private", OnlineSpeechApi.personalHotwordSourceSignature(tmpDir, "a=b", privateSession = true))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test fun `双向流式 100ms 音频帧直发不经 GZIP 且支持匿名 uid`() {
        val pcm = ByteArray(api.LIVE_PACKET_BYTES) { (it % 127).toByte() }
        val rawFrame = api.encodeAudio(pcm, last = false, compress = false)
        assertEquals(0x20.toByte(), rawFrame[1])
        assertEquals(0x00.toByte(), rawFrame[2]) // SERIAL_NONE | COMPRESS_NONE
        assertEquals(8 + pcm.size, rawFrame.size)
        assertArrayEquals(pcm, rawFrame.copyOfRange(8, rawFrame.size))

        val emptyLast = api.encodeAudio(ByteArray(0), last = true, compress = false)
        assertEquals(0x22.toByte(), emptyLast[1])
        assertEquals(0x00.toByte(), emptyLast[2])
        assertEquals(8, emptyLast.size)

        val req = api.requestJson(api.optionsForEndpoint("wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async", userId = "cyime-anon-123"))
        assertEquals("cyime-anon-123", req.getJSONObject("user").getString("uid"))
    }
}
