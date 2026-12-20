package com.kingzcheung.xime.speech

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

private fun encode(pcm: FloatArray): String {
    val b = ByteBuffer.allocate(pcm.size * 4).order(ByteOrder.LITTLE_ENDIAN)
    pcm.forEach(b::putFloat)
    return Base64.getEncoder().encodeToString(b.array())
}
private fun exchange(line: String): String {
    println(line); System.out.flush()
    return checkNotNull(readlnOrNull()) { "Replay bridge closed" }
}
private fun decode(s: String) = String(Base64.getDecoder().decode(s), Charsets.UTF_8)

/** Reuses production segmentation and transcript assembly; no Android or microphone involved. */
fun main(args: Array<String>) {
    for (file in File(args[0]).listFiles().orEmpty().filter { it.name.endsWith(".raw.f32") }.sortedBy { it.name }) {
        val buffer = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val pcm = FloatArray(buffer.remaining()).also { buffer.get(it) }
        if (args.getOrNull(1) == "ja") {
            error("JapaneseZipformerDecoding.kt was removed in ffa257584; Japanese Zipformer replay is no longer wired.")
        }
        // Optional variants: single, refinement, refinement-whole, single-pause<ms>, xasr.
        val modes = System.getenv("CYIME_REPLAY_MODES")?.split(',')?.filter { it.isNotBlank() } ?: listOf("single", "refinement")
        for (mode in modes) {
            exchange("CASE\t${file.name.removeSuffix(".raw.f32")}\t$mode")
            val level = SpeechDetectionLevel()
            val whole = mode == "refinement-whole"
            val standaloneOffline = mode == "xasr"
            val first = SpeechTranscript()
            val second = SpeechTranscript(keepMarks = whole || standaloneOffline, pauseMarks = false)
            var lastId = -1L
            var count = 0
            val detector = object : SpeechDetector {
                override fun speech(frame: FloatArray) = exchange("VAD\t${encode(level.process(frame))}") == "1"
                override fun reset() { exchange("RESET"); level.reset() }
            }
            lateinit var segmenter: SpeechSegmenter
            val single = mode.startsWith("single")
            val pauses = mutableListOf<Int>()
            var fed = 0
            val minPause = when {
                mode == "single" -> 0
                standaloneOffline -> 1800
                mode.contains("-pause") -> mode.substringAfter("-pause").toInt()
                else -> 2500
            }
            segmenter = SpeechSegmenter(
                detector,
                if (single) 12000 else if (whole || standaloneOffline) WHOLE_SENTENCE_MAX_SEGMENT_MS else 6000,
                { id, audio ->
                    if (standaloneOffline) return@SpeechSegmenter
                    if (id != lastId) { lastId = id; count = 0 }
                    count += audio.size
                    val partial = decode(exchange("AUDIO\t${encode(audio)}"))
                    segmenter.charactersPerSecond = cleanSpeechText(partial).length / (count / 16000f).coerceAtLeast(.5f)
                },
                { id, audio, boundary ->
                    val parts = exchange("END\t$boundary\t${encode(audio)}").split('|')
                    first.update(id, decode(parts[0]), boundary)
                    second.update(id, cleanSenseVoiceText(decode(parts[1]), keepMarks = whole || standaloneOffline), boundary)
                    if (whole && boundary == SpeechBoundary.PAUSE) pauses.add(fed)
                },
                minimumPauseMs = minPause,
                useEnergyPause = false,
                resetDetectorOnPause = true,
            )
            for (offset in pcm.indices step 1600) { fed = minOf(offset + 1600, pcm.size); segmenter.accept(pcm.copyOfRange(offset, fed)) }
            segmenter.finishInput()
            // 整句定稿 end of input: the whole raw recording, cut like LocalSpeechSession, read once more.
            val reread = if (whole) SpeechTranscript(keepMarks = true, pauseMarks = false).let { t ->
                wholeSessionChunks(pcm.size, pauses).forEachIndexed { i, (a, b) ->
                    t.update(i.toLong(), cleanSenseVoiceText(decode(exchange("REREAD\t${encode(pcm.copyOfRange(a, b))}")), keepMarks = true), SpeechBoundary.PAUSE)
                }
                t.text()
            } else null
            fun text(value: String) = Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))
            val firstOut = if (standaloneOffline) second.text() else first.text()
            exchange("DONE\t${text(firstOut)}\t${text(reread?.ifEmpty { null } ?: second.text())}")
        }
    }
}
