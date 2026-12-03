package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioInput
import java.io.Closeable

/**
 * One finished utterance (`final` event, file segment). [words] only when `timestamps` was asked for and the engine's
 * times matched the text (roadmap D256 - D260).
 * zh-CN: 一个已结束的语句 (`final` 事件, 文件语音段). 只有请求了 `timestamps` 且引擎的时间与文字对得上时才有 [words] (路线图 D256 - D260).
 */
data class Utterance(
    val text: String,
    val segmentIndex: Int,
    val startMillis: Long,
    val endMillis: Long,
    val language: String? = null,
    val emotion: String? = null,
    val event: String? = null,
    val words: List<Word>? = null,
)

/** What a [Dictation] reports while it consumes audio. zh-CN: [Dictation] 消费音频时报告的内容. */
interface DictationSink {
    fun partial(text: String, segmentIndex: Int)
    fun final(utterance: Utterance)
    fun endpoint()
    fun voiceActivity(active: Boolean)

    /** A word timestamps warning of D261, before the final it concerns. zh-CN: D261 的字词时间戳警告, 在相关的 `final` 之前. */
    fun warning(code: String, message: String) = Unit
}

/**
 * Turns 16 kHz audio into utterances (roadmap D17). [position] counts the samples consumed, [lastActivity] the sample
 * at which speech or new text was last seen (the session's `timeoutMillis` runs from it).
 * zh-CN: 把 16 kHz 音频转为语句 (路线图 D17). [position] 为已消费的采样数, [lastActivity] 为最近一次出现语音或新文本的采样位置 (会话的
 * `timeoutMillis` 从这里起算).
 */
interface Dictation : Closeable {
    val position: Long
    val lastActivity: Long

    /** Texts of the finished utterances so far. zh-CN: 目前已结束语句的文本. */
    val finals: List<String>

    fun accept(samples: FloatArray)

    /** Ends the input; the pending utterance becomes a `final` when [emitFinal]. zh-CN: 结束输入; [emitFinal] 时未结束的语句成为 `final`. */
    fun flush(emitFinal: Boolean)
}

/** A final's text after the [punctuator] of roadmap D107, when `punctuation` is on. zh-CN: `punctuation` 开启时经 [punctuator] 处理后的 `final` 文本. */
internal fun punctuate(text: String, punctuation: Boolean, punctuator: Punctuator?): String =
    if (punctuation && punctuator != null) punctuator.punctuate(text) else text

/** Splits arbitrary chunks into VAD windows. zh-CN: 把任意长度的块切成 VAD 窗口. */
internal class WindowSplitter(private val size: Int) {
    private val pending = FloatArray(size)
    private var filled = 0

    fun split(samples: FloatArray, window: (FloatArray) -> Unit) {
        var offset = 0
        while (offset < samples.size) {
            val count = minOf(size - filled, samples.size - offset)
            System.arraycopy(samples, offset, pending, filled, count)
            filled += count
            offset += count
            if (filled == size) {
                window(pending.copyOf())
                filled = 0
            }
        }
    }

    /** The incomplete last window padded with silence, or null. zh-CN: 以静音补齐的末尾不完整窗口, 或 null. */
    fun remainder(): FloatArray? = if (filled == 0) null else pending.copyOf().also { it.fill(0f, filled, size); filled = 0 }
}

/**
 * Streaming dictation (roadmap D17): an `OnlineRecognizer` stream decodes as audio arrives and reports `partial` per
 * word; the silero VAD closes an utterance after [silenceEndMillis] of silence (or after [MAX_UTTERANCE_MILLIS]), the
 * stream is flushed with a tail of silence, the utterance becomes `final` + `endpoint` when it has text, and the
 * stream starts over. With [gate] (`vad: true`, the default) only speech reaches the recognizer: up to
 * [PREROLL_MILLIS] before the VAD fired, then everything until the utterance closes; without it every sample is
 * decoded. sherpa-onnx's own endpoint rules are off: the session's `silenceEndMillis` cannot change a shared
 * recognizer's configuration. With `punctuation` on, [punctuator] (roadmap D107) punctuates each final, never a
 * partial. With [timestamps] (roadmap D259) the stream's token times of each final are mapped from the samples fed to the
 * stream to those of the session; what is fed and decoded stays the same.
 * zh-CN: 流式听写 (路线图 D17): `OnlineRecognizer` 流随音频到达而解码, 逐词报告 `partial`; silero VAD 在 [silenceEndMillis] 静音后 (或
 * [MAX_UTTERANCE_MILLIS] 后) 结束一个语句, 以一段静音冲刷流, 有文本的语句成为 `final` + `endpoint`, 然后流重新开始. 启用 [gate] 时
 * (`vad: true`, 默认) 只有语音进入识别器: VAD 触发前至多 [PREROLL_MILLIS] 的音频, 之后直到语句结束的全部音频; 不启用时每个采样都被解码.
 * sherpa-onnx 自身的端点规则关闭: 会话的 `silenceEndMillis` 无法改变共享识别器的配置. `punctuation` 开启时, [punctuator] (路线图 D107)
 * 给每句 `final` 加标点, 从不处理 `partial`. 启用 [timestamps] 时 (路线图 D259), 每句 `final` 的 token 时间从送入流的采样换算到会话的采样;
 * 送入与解码的内容不变.
 */
class StreamingDictation(
    private val stream: StreamingStream,
    private val vad: VoiceDetector,
    private val sink: DictationSink,
    private val gate: Boolean,
    private val reportVad: Boolean,
    silenceEndMillis: Long,
    private val punctuation: Boolean,
    private val punctuator: Punctuator? = null,
    private val timestamps: Boolean = false,
    private val onClose: () -> Unit = {},
) : Dictation {

    private val silenceEnd = AudioInput.samples(silenceEndMillis)
    private val windows = WindowSplitter(vad.windowSize)
    private val preroll = ArrayDeque<FloatArray>()
    private val timeline = if (timestamps) FedTimeline() else null
    private val timing = WordTiming(sink)
    private val prerollWindows = maxOf(1, (AudioInput.samples(PREROLL_MILLIS) / vad.windowSize).toInt())

    override var position = 0L
        private set
    override var lastActivity = 0L
        private set
    override val finals = ArrayList<String>()

    private var speech = false
    private var inUtterance = false
    private var utteranceStart = 0L
    private var lastSpeech = 0L
    private var lastPartial = ""
    private var idle = 0L
    private var segmentIndex = 0

    override fun accept(samples: FloatArray) {
        var fed = 0
        windows.split(samples) { chunk ->
            if (window(chunk)) fed++
            if (inUtterance && (position - lastSpeech >= silenceEnd || position - utteranceStart >= MAX_UTTERANCE_SAMPLES)) {
                // Close at once: a long external chunk may hold the start of the next utterance.
                closeUtterance(emitFinal = true)
                fed = 0
            } else if (fed >= DECODE_WINDOWS) {
                decodePartial()
                fed = 0
            }
            if (!gate && !inUtterance && idle >= IDLE_RESET_SAMPLES) {
                // Without the gate, long silence only grows the stream; start it over.
                stream.reset()
                idle = 0
            }
        }
        if (fed > 0) decodePartial()
    }

    override fun flush(emitFinal: Boolean) {
        windows.remainder()?.let { window(it) }
        if (inUtterance || lastPartial.isNotEmpty()) closeUtterance(emitFinal) else stream.reset()
    }

    override fun close() = onClose()

    /** Handles one VAD window; answers whether audio reached the recognizer. zh-CN: 处理一个 VAD 窗口; 返回音频是否送入识别器. */
    private fun window(window: FloatArray): Boolean {
        vad.accept(window)
        while (vad.poll() != null) Unit
        position += window.size
        val now = vad.isSpeech()
        if (now != speech) {
            speech = now
            if (reportVad) sink.voiceActivity(now)
        }
        if (now) {
            lastSpeech = position
            lastActivity = position
        }
        if (!gate) {
            feed(window, position - window.size)
            if (now && !inUtterance) begin(position - window.size)
            idle = if (now) 0 else idle + window.size
            return true
        }
        if (inUtterance) {
            feed(window, position - window.size)
            return true
        }
        preroll.addLast(window)
        while (preroll.size > prerollWindows) preroll.removeFirst()
        if (!now) return false
        var start = position - preroll.sumOf { it.size }
        begin(start)
        while (preroll.isNotEmpty()) {
            val kept = preroll.removeFirst()
            feed(kept, start)
            start += kept.size
        }
        return true
    }

    /**
     * Feeds [samples] that begin at session sample [sessionStart] to the stream; [padding] (the tail of silence) maps to
     * that one sample. zh-CN: 把从会话采样 [sessionStart] 开始的 [samples] 送入流; [padding] (尾部静音) 都对应到这一个采样.
     */
    private fun feed(samples: FloatArray, sessionStart: Long, padding: Boolean = false) {
        timeline?.add(sessionStart, samples.size, padding)
        stream.accept(samples)
    }

    private fun begin(start: Long) {
        inUtterance = true
        utteranceStart = start
        lastSpeech = position
    }

    private fun decodePartial() {
        stream.decode()
        val text = SpeechText.clean(stream.text(), punctuation)
        if (text.isNotEmpty() && text != lastPartial) {
            lastPartial = text
            lastActivity = position
            if (!inUtterance) begin(position)
            sink.partial(text, segmentIndex)
        }
    }

    private fun closeUtterance(emitFinal: Boolean) {
        feed(FloatArray(TAIL_PADDING_SAMPLES), position, padding = true)
        stream.decode()
        val recognized = SpeechText.clean(stream.text(), punctuation)
        val times = timeline?.takeIf { emitFinal && recognized.isNotEmpty() }?.let { line -> stream.times()?.let(line::toSession) }
        stream.reset()
        if (emitFinal && recognized.isNotEmpty()) {
            val text = punctuate(recognized, punctuation, punctuator)
            val end = if (lastSpeech > utteranceStart) lastSpeech else position
            val startMillis = AudioInput.millis(utteranceStart)
            val endMillis = AudioInput.millis(end)
            val words = if (timestamps) timing.words(text, times, startMillis, endMillis) else null
            sink.final(Utterance(text, segmentIndex, startMillis, endMillis, words = words))
            sink.endpoint()
            finals += text
            segmentIndex++
        }
        inUtterance = false
        lastPartial = ""
        preroll.clear()
        idle = 0
    }

    companion object {
        /**
         * Audio before the VAD fired that opens an utterance. It must reach back into the silence before the first
         * word: the streaming transducers lose up to two seconds of words when their stream starts inside speech
         * (device measurement of roadmap P3.2: a stream started 448 ms into `en.wav` drops five words, one started at
         * 224 ms none), and the VAD fires 0.3 to 0.5 s after the speech began.
         * zh-CN: 开启语句时 VAD 触发之前的音频. 它必须回溯到首个词之前的静音: 流式 transducer 的流若从语音中间开始, 会丢掉至多两秒的词
         * (路线图 P3.2 的设备实测: 从 `en.wav` 448 ms 处开始的流丢了五个词, 从 224 ms 开始的一个不丢), 而 VAD 在语音开始 0.3 到 0.5 秒后才触发.
         */
        const val PREROLL_MILLIS = 1000L
        const val MAX_UTTERANCE_MILLIS = 20_000L
        private val MAX_UTTERANCE_SAMPLES = AudioInput.samples(MAX_UTTERANCE_MILLIS)
        private val TAIL_PADDING_SAMPLES = AudioInput.samples(400).toInt()
        private val IDLE_RESET_SAMPLES = AudioInput.samples(10_000)

        /** Decode at least every 10 windows (320 ms) inside long chunks, so partials keep coming. zh-CN: 长块中至少每 10 个窗口 (320 ms) 解码一次, 使 partial 持续到达. */
        private const val DECODE_WINDOWS = 10
    }
}

/**
 * Dictation with an offline model (SenseVoice, roadmap D17): the silero VAD cuts speech segments (at most
 * [MAX_SEGMENT_MILLIS] each), every segment is recognized as soon as it ends and the utterance so far is reported as
 * `partial` (segment level, not word level); [silenceEndMillis] of silence after the last segment turns the utterance
 * into `final` + `endpoint`. The `language`, `emotion` and `event` of a final come from its last segment. A
 * [punctuator] (roadmap D107, none for SenseVoice, which punctuates itself) works on finals as in [StreamingDictation].
 * The recognizer hears up to [prerollMillis] of the audio before each segment as well (roadmap P13, D232), never audio
 * it already heard as part of the previous segment; the reported times stay those of the VAD. With [timestamps] (roadmap
 * D259, D260) each segment's token times are moved to session samples (the start of the audio heard: the segment start
 * less its preroll) and the tokens of all segments of a final are aligned with its text.
 * zh-CN: 离线模型听写 (SenseVoice, 路线图 D17): silero VAD 切出语音段 (每段至多 [MAX_SEGMENT_MILLIS]), 每段一结束即识别, 当前语句以
 * `partial` 报告 (段级而非词级); 最后一段之后静音 [silenceEndMillis] 时语句成为 `final` + `endpoint`. `final` 的 `language`, `emotion` 与
 * `event` 取自其最后一段. [punctuator] (路线图 D107, SenseVoice 自带标点因此没有) 与 [StreamingDictation] 一样只处理 `final`.
 * 识别器同时收到每段之前至多 [prerollMillis] 的音频 (路线图 P13, D232), 但不会收到已作为上一段识别过的音频; 报告的时间仍是 VAD 的时间.
 * 启用 [timestamps] 时 (路线图 D259, D260), 每段的 token 时间换算到会话采样 (以听到的音频起点, 即段起点减去前置缓冲为原点), 一句 `final`
 * 各段的 token 依次接起来与其文字对齐.
 */
class OfflineDictation(
    private val recognizer: SegmentRecognizer,
    private val vad: VoiceDetector,
    private val sink: DictationSink,
    private val reportVad: Boolean,
    silenceEndMillis: Long,
    private val punctuation: Boolean,
    private val punctuator: Punctuator? = null,
    prerollMillis: Long = PREROLL_MILLIS,
    private val timestamps: Boolean = false,
    private val onClose: () -> Unit = {},
) : Dictation {

    private val silenceEnd = AudioInput.samples(silenceEndMillis)
    private val windows = WindowSplitter(vad.windowSize)
    private val parts = ArrayList<Pair<VoiceSegment, RecognizedText>>()
    private val timing = WordTiming(sink)
    private val preroll = AudioInput.samples(prerollMillis).toInt()
    private val history = AudioHistory(if (preroll > 0) preroll + HISTORY_LOOKBACK_SAMPLES else 0)

    override var position = 0L
        private set
    override var lastActivity = 0L
        private set
    override val finals = ArrayList<String>()

    private var speech = false
    private var segmentIndex = 0

    /** The audio before the speech the VAD is in, kept when it began, and the sample it starts at. zh-CN: VAD 当前所处语音之前的音频 (语音开始时保留) 及其起始采样. */
    private var before: FloatArray? = null
    private var beforeStart = 0L

    /** The sample after the last one the recognizer heard. zh-CN: 识别器已听到的最后一个采样之后的位置. */
    private var heardUntil = 0L

    override fun accept(samples: FloatArray) = windows.split(samples, ::window)

    override fun flush(emitFinal: Boolean) {
        windows.remainder()?.let(::window)
        vad.flush()
        drain()
        if (parts.isNotEmpty()) closeUtterance(emitFinal)
    }

    override fun close() = onClose()

    private fun window(window: FloatArray) {
        history.add(window)
        vad.accept(window)
        position += window.size
        val now = vad.isSpeech()
        if (now && !speech && preroll > 0) {
            // The VAD starts its segment a little before this window (two windows and its minimum speech), so the history
            // reaches back the preroll before that start.
            before = history.copy()
            beforeStart = position - (before?.size ?: 0)
        }
        if (now != speech) {
            speech = now
            if (reportVad) sink.voiceActivity(now)
        }
        if (now) lastActivity = position
        drain()
        val last = parts.lastOrNull()?.first ?: return
        if (!speech && position - last.end >= silenceEnd) closeUtterance(emitFinal = true)
    }

    private fun drain() {
        while (true) {
            val segment = vad.poll() ?: return
            val heard = withPreroll(segment)
            val result = if (timestamps) recognizer.recognizeTimed(heard) else recognizer.recognize(heard)
            heardUntil = maxOf(heardUntil, segment.end)
            val text = SpeechText.clean(result.text, punctuation)
            if (text.isEmpty()) continue
            val origin = segment.start - (heard.size - segment.samples.size)
            parts += segment to result.copy(text = text, times = result.times?.shifted(origin))
            lastActivity = position
            sink.partial(SpeechText.join(parts.map { it.second.text }), segmentIndex)
        }
    }

    /**
     * [segment]'s samples after up to [preroll] samples of the audio before it: kept when the speech began, never before
     * the end of the previous segment.
     * zh-CN: [segment] 的采样, 前面加上它之前至多 [preroll] 个采样的音频: 取自语音开始时保留的音频, 不早于上一段的结尾.
     */
    private fun withPreroll(segment: VoiceSegment): FloatArray {
        val kept = before ?: return segment.samples
        before = null
        val from = maxOf(segment.start - preroll, heardUntil, beforeStart)
        val to = minOf(segment.start, beforeStart + kept.size)
        if (from >= to) return segment.samples
        val head = kept.copyOfRange((from - beforeStart).toInt(), (to - beforeStart).toInt())
        return head + segment.samples
    }

    private fun closeUtterance(emitFinal: Boolean) {
        val recognized = SpeechText.join(parts.map { it.second.text })
        if (emitFinal && recognized.isNotEmpty()) {
            val text = punctuate(recognized, punctuation, punctuator)
            val tags = parts.last().second
            val startMillis = AudioInput.millis(parts.first().first.start)
            val endMillis = AudioInput.millis(parts.last().first.end)
            val words = if (!timestamps) null else {
                val times = parts.map { it.second.times }
                timing.words(text, if (times.any { it == null }) null else TokenTimes.concat(times.filterNotNull()), startMillis, endMillis)
            }
            sink.final(
                Utterance(
                    text, segmentIndex, startMillis, endMillis,
                    SpeechText.tag(tags.language), SpeechText.tag(tags.emotion), SpeechText.tag(tags.event), words,
                ),
            )
            sink.endpoint()
            finals += text
            segmentIndex++
        }
        parts.clear()
    }

    companion object {
        const val MAX_SEGMENT_MILLIS = 20_000L

        /**
         * Audio before a VAD segment that the recognizer hears too (roadmap P13, D232). The silero VAD of sherpa-onnx
         * 1.13.8 starts a segment 26 ms before the first of nine windows in a row over its threshold, so a quiet first
         * syllable (a weak initial, a speaker away from the microphone) fell outside the segment and SenseVoice lost the
         * first one or two characters ("返回测试" heard as "回测试"). Measured on the PC with seven recorded Chinese
         * sentences at a peak of -40 dBFS: 34 leading characters lost without it, 8 with 500 ms, none with 1000 ms (the
         * value of [StreamingDictation.PREROLL_MILLIS]).
         * zh-CN: 识别器同时收到的 VAD 语音段之前的音频 (路线图 P13, D232). sherpa-onnx 1.13.8 的 silero VAD 把语音段起点定在连续 9 个超过阈值的
         * 窗口中第一个窗口之前 26 ms, 因此轻的首音节 (弱声母, 离麦克风较远) 落在段外, SenseVoice 丢掉开头一两个字 ("返回测试" 识别成 "回测试").
         * 电脑上用 7 段中文真人录音在峰值 -40 dBFS 实测: 不加时开头共丢 34 个字, 加 500 ms 丢 8 个, 加 1000 ms ([StreamingDictation.PREROLL_MILLIS]
         * 的取值) 不丢.
         */
        const val PREROLL_MILLIS = 1000L

        /** History beyond the preroll: the VAD's own lookback (two windows and 0.25 s) with room to spare. zh-CN: 预滚之外的历史: VAD 自身的回溯 (两个窗口加 0.25 秒) 并留有余量. */
        private val HISTORY_LOOKBACK_SAMPLES = AudioInput.samples(1000).toInt()
    }
}

/**
 * Which session sample each sample fed to a streaming stream came from (roadmap D259): pieces of contiguous audio, the
 * tail padding mapped to one sample. Pieces further back than [KEEP_SAMPLES] are dropped (a stream's tokens never reach
 * back past its last reset, at most an utterance and the idle time before it).
 * zh-CN: 送入流式识别流的每个采样来自哪个会话采样 (路线图 D259): 若干段连续音频, 尾部静音对应到一个采样. 早于 [KEEP_SAMPLES] 的段被丢弃
 * (流的 token 不会早于上次 reset, 至多一个语句加上它之前的空闲时间).
 */
internal class FedTimeline {
    private class Piece(val fedStart: Long, val sessionStart: Long, var length: Long, val padding: Boolean)

    private val pieces = ArrayDeque<Piece>()

    /** Samples fed since the stream was created. zh-CN: 流创建以来送入的采样数. */
    var fed = 0L
        private set

    fun add(sessionStart: Long, length: Int, padding: Boolean = false) {
        if (length <= 0) return
        val last = pieces.lastOrNull()
        if (last != null && !padding && !last.padding && last.fedStart + last.length == fed && last.sessionStart + last.length == sessionStart) {
            last.length += length
        } else {
            pieces.addLast(Piece(fed, sessionStart, length.toLong(), padding))
        }
        fed += length
        while (pieces.size > 1 && pieces.first().let { it.fedStart + it.length } < fed - KEEP_SAMPLES) pieces.removeFirst()
    }

    /**
     * The session sample of fed sample [sample]; before the first kept piece, that piece's start.
     * zh-CN: 送入的第 [sample] 个采样对应的会话采样; 早于保留的第一段时取该段的起点.
     */
    fun session(sample: Long): Long {
        for (index in pieces.indices.reversed()) {
            val piece = pieces[index]
            if (sample >= piece.fedStart) return piece.sessionStart + if (piece.padding) 0 else minOf(sample - piece.fedStart, piece.length)
        }
        return pieces.firstOrNull()?.sessionStart ?: 0L
    }

    fun toSession(times: TokenTimes): TokenTimes = TokenTimes(times.tokens, LongArray(times.starts.size) { session(times.starts[it]) })

    companion object {
        val KEEP_SAMPLES = AudioInput.samples(60_000)
    }
}

/**
 * The last [capacity] samples of a stream, in order. zh-CN: 一个音频流最近的 [capacity] 个采样, 按顺序保存.
 */
internal class AudioHistory(private val capacity: Int) {
    private val ring = FloatArray(capacity)
    private var end = 0
    private var size = 0

    fun add(samples: FloatArray) {
        if (capacity == 0) return
        var offset = maxOf(0, samples.size - capacity)
        while (offset < samples.size) {
            val count = minOf(capacity - end, samples.size - offset)
            System.arraycopy(samples, offset, ring, end, count)
            end = (end + count) % capacity
            offset += count
        }
        size = minOf(capacity, size + samples.size)
    }

    /** The kept samples, oldest first. zh-CN: 保存的采样, 最早的在前. */
    fun copy(): FloatArray {
        val out = FloatArray(size)
        val start = (end - size + capacity) % maxOf(1, capacity)
        val first = minOf(size, capacity - start)
        System.arraycopy(ring, start, out, 0, first)
        System.arraycopy(ring, 0, out, first, size - first)
        return out
    }
}
