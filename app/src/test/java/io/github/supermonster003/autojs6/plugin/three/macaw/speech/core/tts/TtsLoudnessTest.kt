package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * The loudness of the synthesized audio (roadmap P14.3, D237): the BS.1770 measurement at every sample rate of the
 * catalog, the gain to -18 LUFS in both directions, its limits, and a limiter that keeps the peaks at -1 dBFS without
 * clipping.
 * zh-CN: 合成音频的响度 (路线图 P14.3, D237): 在目录的各采样率下的 BS.1770 测量, 双向调到 -18 LUFS 的增益及其上限, 以及把峰值保持在 -1 dBFS 而不削波的限幅器.
 */
class TtsLoudnessTest {

    private fun tone(rate: Int, seconds: Double, amplitude: Double, hz: Double = 997.0) =
        FloatArray((rate * seconds).toInt()) { (amplitude * sin(2 * PI * hz * it / rate)).toFloat() }

    private fun amplitude(db: Double) = 10.0.pow(db / 20)

    private fun peakDb(samples: FloatArray) = 20 * log10(samples.maxOf { abs(it) }.toDouble())

    @Test
    fun `a full scale 997 Hz sine measures -3 LUFS at every sample rate`() {
        for (rate in listOf(8000, 16000, 22050, 24000, 44100, 48000)) {
            assertEquals("$rate Hz", -3.01, TtsLoudness(rate).loudness(tone(rate, 2.0, 1.0))!!, 0.15)
            assertEquals("$rate Hz", -23.01, TtsLoudness(rate).loudness(tone(rate, 2.0, 0.1))!!, 0.15)
        }
    }

    @Test
    fun `pauses do not count`() {
        val rate = 16000
        val speech = tone(rate, 2.0, 0.1)
        val paused = speech + FloatArray(rate * 3) + speech
        assertEquals(-23.0, TtsLoudness(rate).loudness(paused)!!, 0.6)
    }

    @Test
    fun `a short piece is measured over its own length`() {
        val rate = 16000
        assertEquals(-23.0, TtsLoudness(rate).loudness(tone(rate, 0.2, 0.1))!!, 0.3)
    }

    @Test
    fun `quiet and loud pieces reach the target`() {
        for (rate in listOf(8000, 16000, 44100)) {
            for (level in listOf(-39.0, -28.0, -21.0, -12.0)) {
                val loudness = TtsLoudness(rate)
                val out = loudness.level(tone(rate, 1.5, amplitude(level)))
                assertEquals("$rate Hz from $level dBFS", TtsLoudness.TARGET_LUFS, loudness.loudness(out)!!, 0.1)
            }
        }
    }

    @Test
    fun `the gain has a limit, silence stays as it is`() {
        val loudness = TtsLoudness(16000)
        assertEquals(TtsLoudness.MAX_GAIN_DB, loudness.gainDb(tone(16000, 1.0, amplitude(-45.0))), 0.001)
        val silence = FloatArray(16000)
        assertNull(loudness.loudness(silence))
        assertSame(silence, loudness.level(silence))
        val faint = tone(16000, 0.15, amplitude(-62.0))
        assertSame(faint, loudness.level(faint))
        val empty = FloatArray(0)
        assertSame(empty, loudness.level(empty))
    }

    @Test
    fun `peaks are limited to the ceiling without clipping`() {
        // A quiet piece with one loud syllable: the crest of speech.
        for (rate in listOf(8000, 16000, 22050, 44100)) {
            val piece = tone(rate, 2.0, amplitude(-36.0))
            val start = rate
            for (index in 0 until rate / 50) piece[start + index] += (amplitude(-10.0) * sin(2 * PI * 300 * index / rate)).toFloat()
            val loudness = TtsLoudness(rate)
            val out = loudness.level(piece)
            assertTrue("$rate Hz: ${peakDb(out)}", peakDb(out) <= TtsLoudness.CEILING_DB + 0.001)
            assertTrue("the limiter works: ${peakDb(out)}", peakDb(out) > TtsLoudness.CEILING_DB - 1.5)
            assertTrue("at most 6 dB of limiting", loudness.gainDb(piece) + peakDb(piece) <= TtsLoudness.CEILING_DB + TtsLoudness.MAX_LIMIT_DB + 0.001)
            // Nothing is flattened: no two neighbouring samples sit on the ceiling together.
            var flat = 0
            for (index in 1 until out.size) if (abs(out[index]) >= TtsLoudness.CEILING * 0.9999f && abs(out[index - 1]) >= TtsLoudness.CEILING * 0.9999f) flat++
            assertTrue("$rate Hz: $flat flat samples", flat <= 1)
            // Away from the syllable only the gain is applied.
            assertEquals(amplitude(loudness.gainDb(piece)), (out[rate / 2 + 7] / piece[rate / 2 + 7]).toDouble(), 0.001)
        }
    }

    @Test
    fun `peaks are kept even where the gain is zero`() {
        val rate = 16000
        val loudness = TtsLoudness(rate)
        val piece = FloatArray(rate)
        piece[rate / 2] = 1.2f
        val out = loudness.level(piece)
        assertNotSame(piece, out)
        assertTrue(out.all { abs(it) <= TtsLoudness.CEILING })
        assertTrue("every sample is finite", loudness.level(tone(rate, 1.0, 1.4)).all { it.isFinite() && abs(it) <= TtsLoudness.CEILING })
    }

    @Test
    fun `rates below the weighting are left alone`() {
        val piece = FloatArray(1000) { 0.25f }
        assertSame(piece, TtsLoudness(1000).level(piece))
    }
}
