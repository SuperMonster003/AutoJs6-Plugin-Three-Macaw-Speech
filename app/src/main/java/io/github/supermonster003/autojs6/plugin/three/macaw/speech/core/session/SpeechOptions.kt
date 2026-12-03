package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.SpeechException
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.autojs.plugin.speech.api.SpeechLimits
import org.autojs.plugin.speech.api.SpeechOptionKeys

/**
 * Read access to one request Bundle (or a map in the JVM tests): [value] answers the raw value, a nested Bundle as an
 * [OptionSource] and a list of Bundles as a list of [OptionSource].
 * zh-CN: 对一个请求 Bundle (JVM 测试中为 map) 的读取: [value] 返回原始值, 嵌套 Bundle 为 [OptionSource], Bundle 列表为 [OptionSource] 列表.
 */
interface OptionSource {
    fun has(key: String): Boolean
    fun value(key: String): Any?
}

/** The [OptionSource] of a plain map. zh-CN: 普通 map 的 [OptionSource]. */
class MapOptionSource(private val map: Map<String, Any?>) : OptionSource {
    override fun has(key: String) = map.containsKey(key)

    override fun value(key: String): Any? = when (val value = map[key]) {
        is Map<*, *> -> MapOptionSource(value.entries.associate { it.key.toString() to it.value })
        is List<*> -> value.map { item -> if (item is Map<*, *>) MapOptionSource(item.entries.associate { it.key.toString() to it.value }) else item }
        else -> value
    }
}

/** Dictation options (`openSession`, `thenListen`; roadmap appendix B.2). zh-CN: 听写选项 (附录 B.2). */
data class ListenOptions(
    val model: String? = null,
    val language: String? = null,
    val source: String = SpeechContract.SOURCE_MIC,
    val vad: Boolean = true,
    val silenceEndMillis: Long = SpeechLimits.DEFAULT_SILENCE_END_MILLIS,
    val maxDurationMillis: Long = SpeechLimits.DEFAULT_MAX_DURATION_MILLIS,
    val timeoutMillis: Long = SpeechLimits.DEFAULT_TIMEOUT_MILLIS,
    val hotwords: List<String> = emptyList(),
    val punctuation: Boolean = true,
    /**
     * `keepLoaded` of contract version 3 (roadmap D184, D196): the session's engines stay loaded under a lease for this
     * many minutes after it ends, [SpeechLimits.KEEP_LOADED_UNTIL_RELEASED] until the lease is released; null keeps nothing.
     * zh-CN: 契约版本 3 的 `keepLoaded` (路线图 D184, D196): 会话结束后其引擎以租约保持加载这么多分钟, [SpeechLimits.KEEP_LOADED_UNTIL_RELEASED]
     * 表示直到租约被归还; null 表示不保持.
     */
    val keepLoaded: Int? = null,
    /** `timestamps` (roadmap P15.3, D256): every final carries its words. zh-CN: `timestamps` (路线图 P15.3, D256): 每个 final 带上其字词. */
    val timestamps: Boolean = false,
    /**
     * The contract version the request was stamped with; `MICROPHONE_BUSY` only answers version 3 (roadmap D272).
     * zh-CN: 请求所带的契约版本; `MICROPHONE_BUSY` 只应答版本 3 (路线图 D272).
     */
    val callVersion: Int = SpeechContract.CALL_VERSION_1,
) {
    val isExternal: Boolean get() = source == SpeechContract.SOURCE_EXTERNAL
}

/** File recognition options (`recognizeFile`). zh-CN: 文件识别选项. */
data class RecognizeOptions(
    val model: String? = null,
    val language: String? = null,
    val hotwords: List<String> = emptyList(),
    val punctuation: Boolean = true,
    val vad: Boolean = true,
    val displayName: String? = null,
    /** `timestamps` (roadmap P15.3, D256): every segment carries its words. zh-CN: `timestamps` (路线图 P15.3, D256): 每个语音段带上其字词. */
    val timestamps: Boolean = false,
)

/** Voice activity options (`detectVoice`); null means the default of the VAD. zh-CN: 语音活动检测选项; null 取 VAD 默认值. */
data class VadOptions(
    val model: String? = null,
    val threshold: Float? = null,
    val minSpeechMillis: Long? = null,
    val minSilenceMillis: Long? = null,
)

/** One wake keyword as the script wrote it (roadmap D18). zh-CN: 脚本所写的一个唤醒关键词 (路线图 D18). */
data class Keyword(val text: String, val boost: Float? = null, val threshold: Float? = null)

/** Wake session options (`openWakeSession`). zh-CN: 唤醒会话选项. */
data class WakeOptions(
    val keywords: List<Keyword>,
    val model: String? = null,
    val minIntervalMillis: Long = SpeechLimits.DEFAULT_MIN_INTERVAL_MILLIS,
    val thenListen: ListenOptions? = null,
    /** `keepLoaded` of contract version 3 (roadmap D184): see [ListenOptions.keepLoaded]. zh-CN: 契约版本 3 的 `keepLoaded` (路线图 D184): 见 [ListenOptions.keepLoaded]. */
    val keepLoaded: Int? = null,
    /**
     * `background` of contract version 3 (roadmap D190): the session queues as a background holder of [SessionTable].
     * zh-CN: 契约版本 3 的 `background` (路线图 D190): 会话作为 [SessionTable] 的后台持有者排队.
     */
    val background: Boolean = false,
    /** See [ListenOptions.callVersion]. zh-CN: 见 [ListenOptions.callVersion]. */
    val callVersion: Int = SpeechContract.CALL_VERSION_1,
    /**
     * `autoYield` of contract version 3 (roadmap D279): yield the microphone while another app records; null follows the
     * plugin setting for a background session and is off for a foreground one.
     * zh-CN: 契约版本 3 的 `autoYield` (路线图 D279): 其他应用录音时让出麦克风; null 表示后台会话按插件设置, 前台会话不让出.
     */
    val autoYield: Boolean? = null,
)

/**
 * `prepare` options of contract version 3 (roadmap D184, D202): the engines of [model] (or of the default model of
 * [kind]) as a listen or wake session with default options loads them.
 * zh-CN: 契约版本 3 的 `prepare` 选项 (路线图 D184, D202): [model] (或 [kind] 的默认模型) 的引擎, 即默认选项的听写或唤醒会话加载的那些.
 */
data class PrepareOptions(val kind: String, val model: String? = null, val language: String? = null) {
    companion object {
        /** The kinds `prepare` loads (roadmap D202). zh-CN: `prepare` 可加载的种类 (路线图 D202). */
        val KINDS = listOf(SpeechContract.KIND_ASR, SpeechContract.KIND_KWS)
    }
}

/**
 * Synthesis options (`synthesizeToFile`, roadmap D20, appendix B.2): [speaker] stays text (a number or a name, resolved
 * against the model), [speed] 0.5 to 2.0.
 * zh-CN: 合成选项 (`synthesizeToFile`, 路线图 D20, 附录 B.2): [speaker] 保持为文本 (编号或名字, 按模型解析), [speed] 0.5 到 2.0.
 */
data class SynthesizeOptions(
    val text: String,
    val model: String? = null,
    val speaker: String? = null,
    val speed: Float = 1f,
    val format: String = SpeechContract.FORMAT_WAV,
)

/**
 * Parses and checks the request Bundles of contract version 1 (`docs/dev/speech-plugin-protocol-v1.md`) with the same
 * ranges as the host's script layer, so a request that slipped past the host still fails with the documented code:
 * a wrong shape or range is `INVALID_OPTIONS`, a contract ceiling `LIMIT_EXCEEDED`, a request of another contract
 * version `PLUGIN_INCOMPATIBLE`. Unknown keys are ignored (a newer host may add optional keys). Pure Kotlin.
 * zh-CN: 以与宿主脚本层相同的取值范围解析并检查契约版本 1 的请求 Bundle, 越过宿主的请求同样得到文档规定的错误码: 形态或范围错误为
 * `INVALID_OPTIONS`, 契约上限为 `LIMIT_EXCEEDED`, 其他契约版本的请求为 `PLUGIN_INCOMPATIBLE`. 未知键被忽略 (较新的宿主可能追加可选键). 纯 Kotlin.
 */
object SpeechOptions {

    /** `silenceEndMillis` upper bound, as in the host. zh-CN: `silenceEndMillis` 上限, 与宿主一致. */
    const val MAX_SILENCE_END_MILLIS = 60_000L

    /** `minIntervalMillis` upper bound, as in the host. zh-CN: `minIntervalMillis` 上限, 与宿主一致. */
    const val MAX_MIN_INTERVAL_MILLIS = 600_000L

    private val LANGUAGE = Regex("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*")

    fun checkContract(source: OptionSource?) {
        if (source == null || !source.has(SpeechContract.KEY_CONTRACT_VERSION)) return
        val version = (source.value(SpeechContract.KEY_CONTRACT_VERSION) as? Number)?.toInt()
        if (version == null || !SpeechContract.supportsContractVersion(version)) {
            throw SpeechException(SpeechErrorCodes.PLUGIN_INCOMPATIBLE, "Unsupported speech contract version $version")
        }
    }

    /** The contract version a request is stamped with; 1 without a stamp. zh-CN: 请求所带的契约版本; 不带时为 1. */
    fun callVersion(source: OptionSource?): Int =
        (source?.value(SpeechContract.KEY_CONTRACT_VERSION) as? Number)?.toInt() ?: SpeechContract.CALL_VERSION_1

    /**
     * `keepLoaded` of contract version 3 (roadmap D184, D196): [SpeechLimits.KEEP_LOADED_UNTIL_RELEASED] or 1 to
     * [SpeechLimits.MAX_KEEP_LOADED_MINUTES] minutes; 0 keeps nothing, like an absent key. A request of an earlier version
     * never carries it, so the key is read only from version 3 on and ignored before (a version 2 host may not send it).
     * zh-CN: 契约版本 3 的 `keepLoaded` (路线图 D184, D196): [SpeechLimits.KEEP_LOADED_UNTIL_RELEASED] 或 1 到 [SpeechLimits.MAX_KEEP_LOADED_MINUTES]
     * 分钟; 0 与省略一样表示不保留. 较早版本的请求从不带它, 因此只从版本 3 起读取该键, 之前的忽略 (版本 2 的宿主不会发送它).
     */
    private fun keepLoaded(source: OptionSource, label: String): Int? {
        if (callVersion(source) < SpeechContract.CALL_VERSION_3) return null
        val minutes = long(source, SpeechOptionKeys.KEEP_LOADED, label) ?: return null
        if (minutes == 0L) return null
        if (minutes > SpeechLimits.MAX_KEEP_LOADED_MINUTES) limit("$label.keepLoaded is at most ${SpeechLimits.MAX_KEEP_LOADED_MINUTES} minutes, got $minutes")
        if (minutes != SpeechLimits.KEEP_LOADED_UNTIL_RELEASED.toLong() && minutes < 1) {
            invalid("$label.keepLoaded must be ${SpeechLimits.KEEP_LOADED_UNTIL_RELEASED} or between 1 and ${SpeechLimits.MAX_KEEP_LOADED_MINUTES}, got $minutes")
        }
        return minutes.toInt()
    }

    fun listen(source: OptionSource?, label: String = "options"): ListenOptions {
        checkContract(source)
        val given = source ?: MapOptionSource(emptyMap())
        val origin = string(given, SpeechOptionKeys.SOURCE, label) ?: SpeechContract.SOURCE_MIC
        if (origin !in SpeechContract.SOURCES) invalid("$label.source must be one of ${SpeechContract.SOURCES}, got $origin")
        val sampleRate = long(given, SpeechOptionKeys.SAMPLE_RATE, label) ?: SpeechLimits.EXTERNAL_SAMPLE_RATE.toLong()
        if (sampleRate != SpeechLimits.EXTERNAL_SAMPLE_RATE.toLong()) {
            invalid("$label.sampleRate must be ${SpeechLimits.EXTERNAL_SAMPLE_RATE} (16 kHz mono PCM16), got $sampleRate")
        }
        val silenceEnd = long(given, SpeechOptionKeys.SILENCE_END_MILLIS, label) ?: SpeechLimits.DEFAULT_SILENCE_END_MILLIS
        if (silenceEnd !in 1..MAX_SILENCE_END_MILLIS) invalid("$label.silenceEndMillis must be between 1 and $MAX_SILENCE_END_MILLIS, got $silenceEnd")
        val maxDuration = long(given, SpeechOptionKeys.MAX_DURATION_MILLIS, label) ?: SpeechLimits.DEFAULT_MAX_DURATION_MILLIS
        if (maxDuration < 1) invalid("$label.maxDurationMillis must be positive, got $maxDuration")
        if (maxDuration > SpeechLimits.MAX_AUDIO_MILLIS) limit("$label.maxDurationMillis is at most ${SpeechLimits.MAX_AUDIO_MILLIS}, got $maxDuration")
        val timeout = long(given, SpeechOptionKeys.TIMEOUT_MILLIS, label) ?: SpeechLimits.DEFAULT_TIMEOUT_MILLIS
        if (timeout !in 0..SpeechLimits.MAX_AUDIO_MILLIS) invalid("$label.timeoutMillis must be between 0 and ${SpeechLimits.MAX_AUDIO_MILLIS}, got $timeout")
        return ListenOptions(
            model = model(given, label),
            language = language(given, label),
            source = origin,
            vad = boolean(given, SpeechOptionKeys.VAD, label) ?: true,
            silenceEndMillis = silenceEnd,
            maxDurationMillis = maxDuration,
            timeoutMillis = timeout,
            hotwords = hotwords(given, label),
            punctuation = boolean(given, SpeechOptionKeys.PUNCTUATION, label) ?: true,
            keepLoaded = keepLoaded(given, label),
            timestamps = boolean(given, SpeechOptionKeys.TIMESTAMPS, label) ?: false,
            callVersion = callVersion(given),
        )
    }

    fun recognize(source: OptionSource?): RecognizeOptions {
        checkContract(source)
        val given = source ?: MapOptionSource(emptyMap())
        return RecognizeOptions(
            model = model(given, "options"),
            language = language(given, "options"),
            hotwords = hotwords(given, "options"),
            punctuation = boolean(given, SpeechOptionKeys.PUNCTUATION, "options") ?: true,
            vad = boolean(given, SpeechOptionKeys.VAD, "options") ?: true,
            displayName = string(given, SpeechOptionKeys.DISPLAY_NAME, "options"),
            timestamps = boolean(given, SpeechOptionKeys.TIMESTAMPS, "options") ?: false,
        )
    }

    /**
     * `prepare` of contract version 3 (roadmap D184, D202): [SpeechOptionKeys.KIND] `asr` (default) or `kws`, an optional
     * [SpeechOptionKeys.MODEL] (else the default model of the kind) and [SpeechOptionKeys.LANGUAGE] (SenseVoice only).
     * zh-CN: 契约版本 3 的 `prepare` (路线图 D184, D202): [SpeechOptionKeys.KIND] 为 `asr` (默认) 或 `kws`, 可选的 [SpeechOptionKeys.MODEL]
     * (否则取该种类的默认模型) 与 [SpeechOptionKeys.LANGUAGE] (仅 SenseVoice).
     */
    fun prepare(source: OptionSource?): PrepareOptions {
        checkContract(source)
        val given = source ?: MapOptionSource(emptyMap())
        val kind = string(given, SpeechOptionKeys.KIND, "request") ?: SpeechContract.KIND_ASR
        if (kind !in PrepareOptions.KINDS) invalid("request.kind must be one of ${PrepareOptions.KINDS}, got $kind")
        return PrepareOptions(kind, model(given, "request"), language(given, "request"))
    }

    fun vad(source: OptionSource?): VadOptions {
        checkContract(source)
        val given = source ?: MapOptionSource(emptyMap())
        val threshold = float(given, SpeechOptionKeys.VAD_THRESHOLD, "options")
        if (threshold != null && !(threshold > 0f && threshold < 1f)) invalid("options.vadThreshold must be within (0, 1), got $threshold")
        val minSpeech = long(given, SpeechOptionKeys.MIN_SPEECH_MILLIS, "options")
        if (minSpeech != null && minSpeech !in 0..SpeechLimits.MAX_AUDIO_MILLIS) invalid("options.minSpeechMillis is out of range: $minSpeech")
        val minSilence = long(given, SpeechOptionKeys.MIN_SILENCE_MILLIS, "options")
        if (minSilence != null && minSilence !in 0..SpeechLimits.MAX_AUDIO_MILLIS) invalid("options.minSilenceMillis is out of range: $minSilence")
        return VadOptions(model(given, "options"), threshold, minSpeech, minSilence)
    }

    fun wake(source: OptionSource?): WakeOptions {
        checkContract(source)
        val given = source ?: MapOptionSource(emptyMap())
        val raw = given.value(SpeechOptionKeys.KEYWORDS) ?: invalid("options.keywords is required")
        val list = raw as? List<*> ?: invalid("options.keywords must be a list of keyword Bundles")
        if (list.isEmpty()) invalid("options.keywords must hold at least one keyword")
        if (list.size > SpeechLimits.MAX_KEYWORDS) limit("options.keywords holds at most ${SpeechLimits.MAX_KEYWORDS} keywords, got ${list.size}")
        val keywords = list.mapIndexed { index, item ->
            val label = "options.keywords[$index]"
            val keyword = item as? OptionSource ?: invalid("$label must be a Bundle")
            val text = string(keyword, SpeechOptionKeys.KEYWORD, label)?.trim() ?: invalid("$label.keyword is required")
            if (text.isEmpty()) invalid("$label.keyword is empty")
            if (text.length > SpeechLimits.MAX_TOKEN_CHARS) limit("$label.keyword has more than ${SpeechLimits.MAX_TOKEN_CHARS} characters")
            val boost = float(keyword, SpeechOptionKeys.BOOST, label)
            if (boost != null && boost !in -100f..100f) invalid("$label.boost must be between -100 and 100, got $boost")
            val threshold = float(keyword, SpeechOptionKeys.THRESHOLD, label)
            if (threshold != null && threshold !in 0f..1f) invalid("$label.threshold must be between 0 and 1, got $threshold")
            Keyword(text, boost, threshold)
        }
        val interval = long(given, SpeechOptionKeys.MIN_INTERVAL_MILLIS, "options") ?: SpeechLimits.DEFAULT_MIN_INTERVAL_MILLIS
        if (interval !in 0..MAX_MIN_INTERVAL_MILLIS) invalid("options.minIntervalMillis must be between 0 and $MAX_MIN_INTERVAL_MILLIS, got $interval")
        val thenListen = when (val value = given.value(SpeechOptionKeys.THEN_LISTEN)) {
            null -> null
            is OptionSource -> listen(value, "options.thenListen").also {
                if (it.isExternal) invalid("options.thenListen listens to the microphone; source \"external\" is not available")
                if (callVersion(given) >= SpeechContract.CALL_VERSION_3 && value.has(SpeechOptionKeys.KEEP_LOADED)) {
                    invalid("keepLoaded belongs to the wake options, not to options.thenListen")
                }
            }
            else -> invalid("options.thenListen must be a Bundle")
        }
        val version3 = callVersion(given) >= SpeechContract.CALL_VERSION_3
        return WakeOptions(
            keywords, model(given, "options"), interval, thenListen,
            keepLoaded = keepLoaded(given, "options"),
            background = version3 && boolean(given, SpeechOptionKeys.BACKGROUND, "options") == true,
            callVersion = callVersion(given),
            autoYield = if (version3) boolean(given, SpeechOptionKeys.AUTO_YIELD, "options") else null,
        )
    }

    /**
     * `synthesizeToFile`: `text` (1 to `MAX_SYNTH_TEXT_CHARS` UTF-16 units, not blank), `model`, `speaker` (String or
     * integer, at most `MAX_TOKEN_CHARS`), `speed` (0.5 to 2.0) and `format` (`wav`).
     * zh-CN: `synthesizeToFile`: `text` (1 到 `MAX_SYNTH_TEXT_CHARS` 个 UTF-16 单元, 非空白), `model`, `speaker` (字符串或整数, 至多
     * `MAX_TOKEN_CHARS`), `speed` (0.5 到 2.0) 与 `format` (`wav`).
     */
    fun synthesize(source: OptionSource?): SynthesizeOptions {
        checkContract(source)
        val given = source ?: MapOptionSource(emptyMap())
        val text = string(given, SpeechOptionKeys.TEXT, "request") ?: invalid("request.text is required")
        if (text.isBlank()) invalid("request.text must not be blank")
        if (text.length > SpeechLimits.MAX_SYNTH_TEXT_CHARS) limit("request.text has ${text.length} characters; one synthesis takes at most ${SpeechLimits.MAX_SYNTH_TEXT_CHARS}")
        val speaker = when (val value = given.value(SpeechOptionKeys.SPEAKER)) {
            null -> null
            is String -> value.trim().also { if (it.isEmpty() || it.length > SpeechLimits.MAX_TOKEN_CHARS) invalid("request.speaker is not a speaker id or name") }
            is Int, is Long, is Short, is Byte -> (value as Number).toLong().also { if (it < 0) invalid("request.speaker must not be negative, got $it") }.toString()
            else -> invalid("request.speaker must be a speaker id or name")
        }
        val speed = float(given, SpeechOptionKeys.SPEED, "request") ?: 1f
        if (speed < SpeechLimits.MIN_SPEED || speed > SpeechLimits.MAX_SPEED) invalid("request.speed must be between ${SpeechLimits.MIN_SPEED} and ${SpeechLimits.MAX_SPEED}, got $speed")
        val format = string(given, SpeechOptionKeys.FORMAT, "request")?.trim()?.lowercase() ?: SpeechContract.FORMAT_WAV
        if (format !in SpeechContract.FORMATS) invalid("request.format must be one of ${SpeechContract.FORMATS}, got $format")
        return SynthesizeOptions(text, model(given, "request"), speaker, speed, format)
    }

    private fun model(given: OptionSource, label: String): String? {
        val id = string(given, SpeechOptionKeys.MODEL, label) ?: return null
        if (id.isEmpty() || id.length > SpeechLimits.MAX_TOKEN_CHARS) invalid("$label.model is not a valid model id")
        return id
    }

    private fun language(given: OptionSource, label: String): String? {
        val tag = string(given, SpeechOptionKeys.LANGUAGE, label) ?: return null
        if (tag.length > SpeechLimits.MAX_TOKEN_CHARS || !LANGUAGE.matches(tag)) invalid("$label.language is not a language tag: $tag")
        return tag
    }

    private fun hotwords(given: OptionSource, label: String): List<String> {
        val value = given.value(SpeechOptionKeys.HOTWORDS) ?: return emptyList()
        val words = when (value) {
            is Array<*> -> value.toList()
            is List<*> -> value
            else -> invalid("$label.hotwords must be a string array")
        }
        if (words.size > SpeechLimits.MAX_HOTWORDS) limit("$label.hotwords holds at most ${SpeechLimits.MAX_HOTWORDS} words, got ${words.size}")
        return words.mapIndexed { index, word ->
            val text = (word as? String)?.trim() ?: invalid("$label.hotwords[$index] must be a string")
            if (text.isEmpty()) invalid("$label.hotwords[$index] is empty")
            if (text.length > SpeechLimits.MAX_TOKEN_CHARS) limit("$label.hotwords[$index] has more than ${SpeechLimits.MAX_TOKEN_CHARS} characters")
            text
        }
    }

    private fun string(given: OptionSource, key: String, label: String): String? = when (val value = given.value(key)) {
        null -> null
        is String -> value
        else -> invalid("$label.$key must be a string")
    }

    private fun boolean(given: OptionSource, key: String, label: String): Boolean? = when (val value = given.value(key)) {
        null -> null
        is Boolean -> value
        else -> invalid("$label.$key must be a boolean")
    }

    private fun long(given: OptionSource, key: String, label: String): Long? = when (val value = given.value(key)) {
        null -> null
        is Int, is Long, is Short, is Byte -> (value as Number).toLong()
        else -> invalid("$label.$key must be an integer")
    }

    private fun float(given: OptionSource, key: String, label: String): Float? = when (val value = given.value(key)) {
        null -> null
        is Float -> value.takeIf { it.isFinite() } ?: invalid("$label.$key must be finite")
        is Double -> value.takeIf { it.isFinite() }?.toFloat() ?: invalid("$label.$key must be finite")
        is Int, is Long -> (value as Number).toFloat()
        else -> invalid("$label.$key must be a number")
    }

    private fun invalid(message: String): Nothing = throw SpeechException(SpeechErrorCodes.INVALID_OPTIONS, message)

    private fun limit(message: String): Nothing = throw SpeechException(SpeechErrorCodes.LIMIT_EXCEEDED, message)
}
