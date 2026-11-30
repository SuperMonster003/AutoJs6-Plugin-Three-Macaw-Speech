package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.tts

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.tan

/**
 * Brings the audio of every text-to-speech model to one loudness (roadmap P14.3, D237): the catalog voices measured
 * between -17.9 and -28.6 LUFS (a short MeloTTS answer -39), so a volume that suited one was hardly audible with
 * another. [level] measures one generated piece (a clause or a sentence) as ITU-R BS.1770 does (K weighting, blocks of
 * 400 ms every 100 ms, the absolute gate at -70 and the relative gate 10 below), applies one gain up or down to
 * [TARGET_LUFS] and limits the peaks to [CEILING_DB] with a look-ahead limiter, so nothing is clipped. The gain is at
 * most [MAX_GAIN_DB], and at most what makes the limiter take [MAX_LIMIT_DB] off the highest peak; a piece quieter than
 * [SILENCE_LUFS] (the pause at the end of a sentence) stays as it is. Every piece is handled when it arrives, so the
 * first sound is not delayed. Pure Kotlin.
 * zh-CN: 把每个 TTS 模型的音频统一到同一响度 (路线图 P14.3, D237): 目录语音实测在 -17.9 到 -28.6 LUFS 之间 (MeloTTS 的短句为 -39), 同一音量下有的合适,
 * 有的几乎听不见. [level] 按 ITU-R BS.1770 测量生成的一块 (一个分句或一句) 的响度 (K 加权, 每 100 ms 一个 400 ms 的块, 绝对门限 -70, 相对门限低 10),
 * 以一个增益调高或调低到 [TARGET_LUFS], 再用前瞻限幅器把峰值限制在 [CEILING_DB], 因此不会削波. 增益不超过 [MAX_GAIN_DB], 也不超过使限幅器对最高峰值
 * 衰减 [MAX_LIMIT_DB] 的值; 比 [SILENCE_LUFS] 更轻的块 (句末的停顿) 保持不变. 每块到达时即处理, 因此首个声音不会变慢. 纯 Kotlin.
 */
class TtsLoudness(private val sampleRate: Int) {

    private class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    private val shelf: Biquad
    private val highPass: Biquad

    init {
        // The two stages of the K weighting, derived for the sample rate of the model (BS.1770 lists them for 48 kHz).
        val k = tan(PI * 1681.974450955533 / sampleRate)
        val q = 0.7071752369554196
        val vh = 10.0.pow(3.999843853973347 / 20)
        val vb = vh.pow(0.4996667741545416)
        val a0 = 1 + k / q + k * k
        shelf = Biquad((vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
        val hk = tan(PI * 38.13547087602444 / sampleRate)
        val hq = 0.5003270373238773
        val h0 = 1 + hk / hq + hk * hk
        highPass = Biquad(1.0, -2.0, 1.0, 2 * (hk * hk - 1) / h0, (1 - hk / hq + hk * hk) / h0)
    }

    /** [piece] at the target loudness: a new array, or [piece] itself when nothing has to change. zh-CN: 调到目标响度的 [piece]. */
    fun level(piece: FloatArray): FloatArray {
        val gainDb = gainDb(piece)
        val peak = peak(piece)
        if (gainDb == 0.0 && peak <= CEILING) return piece
        val gain = 10.0.pow(gainDb / 20).toFloat()
        val out = FloatArray(piece.size) { piece[it] * gain }
        if (peak * gain > CEILING) limit(out)
        return out
    }

    /** The gain [level] applies to [piece] in dB, before the limiter. zh-CN: [level] 对 [piece] 施加的增益 (dB), 限幅之前. */
    fun gainDb(piece: FloatArray): Double {
        val lufs = loudness(piece) ?: return 0.0
        if (lufs < SILENCE_LUFS) return 0.0
        return minOf(TARGET_LUFS - lufs, MAX_GAIN_DB, CEILING_DB + MAX_LIMIT_DB - db(peak(piece).toDouble()))
    }

    /**
     * The integrated loudness of [samples] in LUFS; null when all of them are below the absolute gate, or when the sample
     * rate is too low for the weighting. Samples shorter than one block are measured as one block of their own length.
     * zh-CN: [samples] 的整体响度 (LUFS); 全部低于绝对门限, 或采样率低到无法加权时为 null. 不足一块的采样以自身长度作一块测量.
     */
    fun loudness(samples: FloatArray): Double? {
        if (samples.isEmpty() || sampleRate < MIN_SAMPLE_RATE) return null
        val hop = sampleRate / 10
        val bins = DoubleArray(samples.size / hop + 1)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        var z1 = 0.0
        var z2 = 0.0
        for (index in samples.indices) {
            val x = samples[index].toDouble()
            val y = shelf.b0 * x + shelf.b1 * x1 + shelf.b2 * x2 - shelf.a1 * y1 - shelf.a2 * y2
            val z = highPass.b0 * y + highPass.b1 * y1 + highPass.b2 * y2 - highPass.a1 * z1 - highPass.a2 * z2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            z2 = z1
            z1 = z
            bins[index / hop] += z * z
        }
        val complete = samples.size / hop
        val blocks = if (complete < BLOCK_HOPS) {
            doubleArrayOf(bins.sum() / samples.size)
        } else {
            DoubleArray(complete - BLOCK_HOPS + 1) { first -> (first until first + BLOCK_HOPS).sumOf { bins[it] } / (hop * BLOCK_HOPS) }
        }
        val audible = blocks.filter { lufs(it) > ABSOLUTE_GATE_LUFS }
        if (audible.isEmpty()) return null
        val relativeGate = lufs(audible.average()) + RELATIVE_GATE_DB
        return lufs(audible.filter { lufs(it) > relativeGate }.average())
    }

    /**
     * Limits [samples] to the ceiling in place: the gain every sample needs, the lowest of them within 5 ms on either
     * side, averaged over the same width. The average at a sample only covers minima that contain it, so it never lets
     * the sample pass the ceiling, and it changes smoothly.
     * zh-CN: 就地把 [samples] 限制在上限之内: 每个采样所需的增益, 取前后各 5 ms 内的最小值, 再以同样宽度平均. 某个采样处的平均只含包含它的最小值, 因此
     * 不会让它越过上限, 且变化平滑.
     */
    private fun limit(samples: FloatArray) {
        val size = samples.size
        val reach = maxOf(1, sampleRate * LIMITER_MILLIS / 1000)
        val need = FloatArray(size) { minOf(1f, CEILING / maxOf(abs(samples[it]), 1e-9f)) }
        val lowest = FloatArray(size)
        val queue = IntArray(size)
        var head = 0
        var tail = 0
        var next = 0
        for (index in 0 until size) {
            while (next < size && next <= index + reach) {
                while (tail > head && need[queue[tail - 1]] >= need[next]) tail--
                queue[tail++] = next++
            }
            while (queue[head] < index - reach) head++
            lowest[index] = need[queue[head]]
        }
        var sum = 0.0
        var from = 0
        var to = 0
        for (index in 0 until size) {
            while (to < size && to <= index + reach) sum += lowest[to++]
            while (from < index - reach) sum -= lowest[from++]
            samples[index] = (samples[index] * (sum / (to - from)).toFloat()).coerceIn(-CEILING, CEILING)
        }
    }

    private fun peak(samples: FloatArray): Float {
        var peak = 0f
        for (sample in samples) peak = maxOf(peak, abs(sample))
        return peak
    }

    private fun lufs(meanSquare: Double): Double = -0.691 + 10 * log10(maxOf(meanSquare, 1e-12))

    private fun db(value: Double): Double = 20 * log10(maxOf(value, 1e-9))

    companion object {
        /** The loudness every voice is brought to, about that of the default Chinese voice. zh-CN: 各语音统一到的响度, 约为默认中文音色的响度. */
        const val TARGET_LUFS = -18.0

        const val CEILING_DB = -1.0
        const val MAX_GAIN_DB = 24.0
        const val MAX_LIMIT_DB = 6.0
        const val SILENCE_LUFS = -60.0

        /** [CEILING_DB] as a sample value. zh-CN: [CEILING_DB] 对应的采样值. */
        val CEILING = 10.0.pow(CEILING_DB / 20).toFloat()

        private const val ABSOLUTE_GATE_LUFS = -70.0
        private const val RELATIVE_GATE_DB = -10.0
        private const val BLOCK_HOPS = 4
        private const val LIMITER_MILLIS = 5

        /** The shelf of the weighting needs its corner below half of the sample rate. zh-CN: 加权的高架滤波器要求转折频率低于采样率的一半. */
        private const val MIN_SAMPLE_RATE = 4000
    }
}
