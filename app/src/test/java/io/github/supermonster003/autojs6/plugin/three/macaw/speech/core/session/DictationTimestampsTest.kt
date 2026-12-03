package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioInput
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.PcmAudio
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Word timestamps through the dictations (roadmap P15.3.4, D256 - D261): streaming times mapped from the fed samples back
 * to the session past the gate, the pre-roll and the tail padding; offline times moved by the segment and its preroll;
 * no change without the option; one warning for a model without times, in `listen` before the final and in `recognize`
 * among the result's warnings.
 * zh-CN: 听写路径上的字词时间戳 (路线图 P15.3.4, D256 - D261): 流式时间从送入的采样映射回会话时间 (经过门控, 预录与尾部补零); 离线时间按
 * 语音段及其预滚平移; 不传选项时不变; 不给时间的模型只有一条警告, `listen` 在 final 之前, `recognize` 在结果的 warnings 里.
 */
class DictationTimestampsTest {

    /**
     * A streaming stream that writes one word `w` per 100 ms of loud audio and gives each word the fed sample at which
     * its 100 ms began, as the engine binding does (D259).
     * zh-CN: 每 100 ms 响亮音频写出一个词 `w` 的流式流, 每个词的时间是其 100 ms 开始时已送入的采样数, 与引擎绑定相同 (D259).
     */
    private class TimedStream : StreamingStream {
        val unit = AudioInput.samples(100)
        var fed = 0L
        var timesCalls = 0
        private val starts = ArrayList<Long>()
        private var loud = 0L
        private var decoded = 0

        override fun accept(samples: FloatArray) {
            for (sample in samples) {
                if (abs(sample) >= 0.1f) {
                    if (loud % unit == 0L) starts += fed
                    loud++
                }
                fed++
            }
        }

        override fun decode() {
            decoded = (loud / unit).toInt()
        }

        override fun text(): String = List(decoded) { "w" }.joinToString(" ")

        override fun times(): TokenTimes {
            timesCalls++
            return TokenTimes(List(decoded) { "▁W" }, LongArray(decoded) { starts[it] })
        }

        override fun reset() {
            loud = 0
            decoded = 0
            starts.clear()
        }

        override fun close() = Unit
    }

    /** Its text is one `w` per 100 ms of loud audio heard, timed within what it heard. zh-CN: 每听到 100 ms 响亮音频一个 `w`, 时间相对所听音频. */
    private class TimedRecognizer(private val timed: Boolean = true) : SegmentRecognizer {
        var timedCalls = 0
        override fun recognize(samples: FloatArray): RecognizedText = RecognizedText(words(samples).first)

        override fun recognizeTimed(samples: FloatArray): RecognizedText {
            if (!timed) return recognize(samples)
            timedCalls++
            val (text, starts) = words(samples)
            return RecognizedText(text, times = TokenTimes(starts.map { "▁W" }, starts.toLongArray()))
        }

        private fun words(samples: FloatArray): Pair<String, List<Long>> {
            val unit = AudioInput.samples(100)
            val starts = ArrayList<Long>()
            var loud = 0L
            samples.forEachIndexed { index, sample ->
                if (abs(sample) >= 0.1f) {
                    if (loud % unit == 0L) starts += index.toLong()
                    loud++
                }
            }
            val count = (loud / unit).toInt()
            return List(count) { "w" }.joinToString(" ") to starts.take(count)
        }
    }

    /** Records the finals and warnings of a dictation. zh-CN: 记录听写的 final 与警告. */
    private class Recorder : DictationSink {
        val log = ArrayList<String>()
        val finals = ArrayList<Utterance>()
        override fun partial(text: String, segmentIndex: Int) = Unit
        override fun final(utterance: Utterance) {
            finals += utterance
            log += "final:${utterance.segmentIndex}:${utterance.text}"
        }

        override fun endpoint() = Unit
        override fun voiceActivity(active: Boolean) = Unit
        override fun warning(code: String, message: String) {
            log += "warning:$code"
        }
    }

    private fun streaming(stream: StreamingStream, sink: DictationSink, timestamps: Boolean, gate: Boolean = true) =
        StreamingDictation(stream, FakeVad(), sink, gate = gate, reportVad = false, silenceEndMillis = 1200, punctuation = false, timestamps = timestamps)

    private fun offline(recognizer: SegmentRecognizer, sink: DictationSink, timestamps: Boolean) =
        OfflineDictation(recognizer, FakeVad(), sink, reportVad = false, silenceEndMillis = 1200, punctuation = false, timestamps = timestamps)

    private fun level(millis: Long, value: Float) = FloatArray(AudioInput.samples(millis).toInt()) { value }

    /** Two utterances: 1 s of speech at 0.5 s, 0.6 s at 3 s. zh-CN: 两句: 0.5 s 处 1 s 语音, 3 s 处 0.6 s. */
    private fun Dictation.twoUtterances() {
        accept(Audio.silence(500))
        accept(Audio.speech(1000))
        accept(Audio.silence(1500))
        accept(Audio.speech(600))
        accept(Audio.silence(1500))
        flush(emitFinal = true)
    }

    /** The checks of P15.3.4 for every final. zh-CN: 对每个 final 做 P15.3.4 的核对. */
    private fun assertWordsFit(utterance: Utterance) {
        val words = requireNotNull(utterance.words) { "no words in $utterance" }
        val texts = words.indices.map { utterance.text.substring(words[it].offset, words.getOrNull(it + 1)?.offset ?: utterance.text.length) }
        assertEquals("the element texts joined are the text", utterance.text, texts.joinToString(""))
        words.zipWithNext().forEach { (a, b) -> assertTrue("never decreasing: $words", a.startMillis <= b.startMillis && a.endMillis == b.startMillis) }
        words.forEach { assertTrue("within the segment: $it in $utterance", it.startMillis >= utterance.startMillis && it.endMillis <= utterance.endMillis) }
        assertEquals(utterance.endMillis, words.last().endMillis)
    }

    @Test
    fun `streaming words are timed in the session past the gate, the pre-roll and the padding`() {
        val events = Recorder()
        streaming(TimedStream(), events, timestamps = true).twoUtterances()
        assertEquals(listOf("final:0:" + List(10) { "w" }.joinToString(" "), "final:1:w w w w w w"), events.log.filter { it.startsWith("final:") })
        events.finals.forEach(::assertWordsFit)
        val (first, second) = events.finals
        assertEquals("the first word starts with the speech", 500L, first.words!!.first().startMillis)
        assertEquals((0 until 10).map { 500L + it * 100 }, first.words!!.map { it.startMillis })
        assertEquals("the second utterance after a reset, the padding and the pre-roll", (0 until 6).map { 3000L + it * 100 }, second.words!!.map { it.startMillis })
        assertTrue("no warning", events.log.none { it.startsWith("warning:") })
    }

    @Test
    fun `streaming words without the gate`() {
        val events = Recorder()
        streaming(TimedStream(), events, timestamps = true, gate = false).twoUtterances()
        assertEquals(2, events.finals.size)
        events.finals.forEach(::assertWordsFit)
        assertEquals(500L, events.finals[0].words!!.first().startMillis)
        assertEquals(3000L, events.finals[1].words!!.first().startMillis)
    }

    @Test
    fun `without the option the finals are as before and no times are asked`() {
        val stream = TimedStream()
        val events = Recorder()
        streaming(stream, events, timestamps = false).twoUtterances()
        assertEquals(2, events.finals.size)
        assertTrue(events.finals.all { it.words == null })
        assertEquals(0, stream.timesCalls)
        val recognizer = TimedRecognizer()
        val offline = Recorder()
        offline(recognizer, offline, timestamps = false).twoUtterances()
        assertEquals(2, offline.finals.size)
        assertTrue(offline.finals.all { it.words == null })
        assertEquals(0, recognizer.timedCalls)
    }

    @Test
    fun `a streaming model without times gives one warning before the first final`() {
        val events = Recorder()
        streaming(FakeStream(), events, timestamps = true).twoUtterances()
        assertEquals(2, events.finals.size)
        assertTrue(events.finals.all { it.words == null })
        val milestones = events.log
        assertEquals(listOf("warning:${SpeechErrorCodes.FEATURE_UNAVAILABLE}"), milestones.filter { it.startsWith("warning:") })
        assertTrue(milestones.indexOf("warning:${SpeechErrorCodes.FEATURE_UNAVAILABLE}") < milestones.indexOfFirst { it.startsWith("final:") })
    }

    @Test
    fun `offline words are moved by the segment and its preroll`() {
        val events = Recorder()
        val dictation = offline(TimedRecognizer(), events, timestamps = true)
        // 0.5 s of room under the VAD threshold, heard through the preroll, then 0.7 s of speech.
        dictation.accept(level(512, 0.01f))
        dictation.accept(level(704, 0.5f))
        dictation.accept(Audio.silence(1500))
        dictation.accept(Audio.speech(600))
        dictation.flush(emitFinal = true)
        assertEquals(2, events.finals.size)
        events.finals.forEach(::assertWordsFit)
        assertEquals((0 until 7).map { 512L + it * 100 }, events.finals[0].words!!.map { it.startMillis })
        assertEquals(2716L, events.finals[1].words!!.first().startMillis)
    }

    @Test
    fun `offline parts of one utterance are joined`() {
        val events = Recorder()
        val dictation = offline(TimedRecognizer(), events, timestamps = true)
        // Two VAD segments 0.5 s apart close into one utterance (silence end 1.2 s).
        dictation.accept(Audio.speech(512))
        dictation.accept(Audio.silence(512))
        dictation.accept(Audio.speech(512))
        dictation.flush(emitFinal = true)
        val utterance = events.finals.single()
        assertWordsFit(utterance)
        assertEquals(listOf(0L, 100L, 200L, 300L, 400L, 1024L, 1124L, 1224L, 1324L, 1424L), utterance.words!!.map { it.startMillis })
    }

    @Test
    fun `recognize lists the warning of a model without times once among the result warnings`() {
        val samples = Audio.silence(500) + Audio.speech(1000) + Audio.silence(1500) + Audio.speech(600) + Audio.silence(1500)
        val earlier = SpeechWarning("UNSUPPORTED_OPTION", "earlier")
        val transcript = FileRecognition.recognize(PcmAudio(samples), "asr.m", null, listOf(earlier)) { sink ->
            offline(TimedRecognizer(timed = false), sink, timestamps = true)
        }
        assertEquals(2, transcript.segments.size)
        assertTrue(transcript.segments.all { it.words == null })
        assertEquals(listOf(earlier, SpeechWarning(SpeechErrorCodes.FEATURE_UNAVAILABLE, WordTimestamps.NO_TIMES_MESSAGE)), transcript.warnings)
        val timed = FileRecognition.recognize(PcmAudio(samples), "asr.m", null, emptyList()) { sink ->
            offline(TimedRecognizer(), sink, timestamps = true)
        }
        assertEquals(emptyList<SpeechWarning>(), timed.warnings)
        timed.segments.forEach(::assertWordsFit)
        assertNull(FileRecognition.recognize(PcmAudio(samples), "asr.m", null, emptyList()) { sink -> offline(TimedRecognizer(), sink, timestamps = false) }.segments.first().words)
    }
}
