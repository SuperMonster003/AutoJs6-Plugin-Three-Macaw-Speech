package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioInput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The preroll of the offline dictation (roadmap P13, D232): the recognizer hears the quiet start of a word that the VAD
 * left outside its segment, never the previous segment again, and the reported times stay those of the VAD.
 * zh-CN: 离线听写的预滚 (路线图 P13, D232): 识别器能听到 VAD 留在语音段外的轻声词头, 不会再次听到上一段, 报告的时间仍是 VAD 的时间.
 */
class OfflineDictationPrerollTest {

    /** Keeps what it was given; its text is the number of 100 ms it heard. zh-CN: 保留收到的音频; 文本为听到的 100 ms 数. */
    private class Hearing : SegmentRecognizer {
        val heard = ArrayList<FloatArray>()
        override fun recognize(samples: FloatArray): RecognizedText {
            heard += samples
            return RecognizedText("s${samples.size / AudioInput.samples(100)}")
        }
    }

    private class Finals : DictationSink {
        val finals = ArrayList<Utterance>()
        override fun partial(text: String, segmentIndex: Int) = Unit
        override fun final(utterance: Utterance) {
            finals += utterance
        }

        override fun endpoint() = Unit
        override fun voiceActivity(active: Boolean) = Unit
    }

    private fun level(millis: Long, value: Float) = FloatArray(AudioInput.samples(millis).toInt()) { value }

    private fun samples(millis: Long) = AudioInput.samples(millis).toInt()

    private fun dictation(recognizer: SegmentRecognizer, sink: DictationSink, vad: VoiceDetector = FakeVad(), preroll: Long = OfflineDictation.PREROLL_MILLIS) =
        OfflineDictation(recognizer, vad, sink, reportVad = false, silenceEndMillis = 1200, punctuation = false, prerollMillis = preroll)

    @Test
    fun `the recognizer hears the quiet start the vad left out`() {
        val hearing = Hearing()
        val sink = Finals()
        val dictation = dictation(hearing, sink)
        // 0.5 s of room, 0.3 s of a soft first syllable under the VAD's threshold, then 0.7 s of loud speech.
        dictation.accept(level(512, 0.01f))
        dictation.accept(level(288, 0.05f))
        dictation.accept(level(704, 0.5f))
        dictation.accept(Audio.silence(1500))
        dictation.flush(emitFinal = true)
        val heard = hearing.heard.single()
        assertEquals("everything before the segment (less than the preroll) and the segment", samples(800) + samples(704), heard.size)
        assertTrue("the soft syllable comes first, before the loud speech", heard.indexOfFirst { it == 0.05f } < heard.indexOfFirst { it == 0.5f })
        assertEquals(samples(288), heard.count { it == 0.05f })
        assertEquals("the reported start is the VAD's", AudioInput.millis(samples(800).toLong()), sink.finals.single().startMillis)
    }

    @Test
    fun `the preroll never reaches into the previous segment`() {
        val hearing = Hearing()
        val dictation = dictation(hearing, Finals())
        dictation.accept(level(1024, 0.5f))
        dictation.accept(level(320, 0.02f))
        dictation.accept(level(512, 0.6f))
        dictation.accept(Audio.silence(1500))
        dictation.flush(emitFinal = true)
        assertEquals(2, hearing.heard.size)
        val second = hearing.heard[1]
        assertTrue("nothing of the first segment again", second.none { it == 0.5f })
        assertEquals("the gap and the second segment", samples(320) + samples(512), second.size)
    }

    @Test
    fun `the preroll is at most a second`() {
        val hearing = Hearing()
        val dictation = dictation(hearing, Finals())
        dictation.accept(level(3008, 0.01f))
        dictation.accept(level(512, 0.5f))
        dictation.flush(emitFinal = true)
        assertEquals(samples(OfflineDictation.PREROLL_MILLIS) + samples(512), hearing.heard.single().size)
    }

    @Test
    fun `speech from the first sample has no preroll`() {
        val hearing = Hearing()
        val dictation = dictation(hearing, Finals())
        dictation.accept(level(1024, 0.5f))
        dictation.flush(emitFinal = true)
        assertEquals(samples(1024), hearing.heard.single().size)
    }

    @Test
    fun `fixed segments without the vad are recognized as they are`() {
        val hearing = Hearing()
        val dictation = dictation(hearing, Finals(), vad = FixedSegments(segmentSamples = samples(1000)))
        dictation.accept(level(2560, 0.3f))
        dictation.flush(emitFinal = true)
        assertEquals(listOf(samples(1000), samples(1000), samples(560)), hearing.heard.map { it.size })
    }

    @Test
    fun `no preroll keeps the segments as the vad cut them`() {
        val hearing = Hearing()
        val dictation = dictation(hearing, Finals(), preroll = 0)
        dictation.accept(level(800, 0.05f))
        dictation.accept(level(704, 0.5f))
        dictation.flush(emitFinal = true)
        assertTrue(hearing.heard.single().all { it == 0.5f })
    }

    @Test
    fun `the audio history keeps the newest samples in order`() {
        val history = AudioHistory(5)
        history.add(floatArrayOf(1f, 2f, 3f))
        assertArrayEquals(floatArrayOf(1f, 2f, 3f), history.copy(), 0f)
        history.add(floatArrayOf(4f, 5f, 6f, 7f))
        assertArrayEquals(floatArrayOf(3f, 4f, 5f, 6f, 7f), history.copy(), 0f)
        history.add(FloatArray(12) { it + 10f })
        assertArrayEquals(floatArrayOf(17f, 18f, 19f, 20f, 21f), history.copy(), 0f)
        assertEquals(0, AudioHistory(0).also { it.add(floatArrayOf(1f)) }.copy().size)
    }
}
