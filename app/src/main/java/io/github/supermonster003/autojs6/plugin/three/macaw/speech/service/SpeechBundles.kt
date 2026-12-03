package io.github.supermonster003.autojs6.plugin.three.macaw.speech.service

import android.os.Bundle
import android.os.Parcel
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.SpeechException
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.analysis.Diarization
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.analysis.LanguageResult
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.analysis.TagResult
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.CommercialUse
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.ModelEntry
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.FileTranscript
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.OptionSource
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.SpeechWarning
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.Utterance
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.VoiceActivity
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.speaker.SpeakerMatch
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.speaker.Voiceprint
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.autojs.plugin.speech.api.SpeechLimits
import org.autojs.plugin.speech.api.SpeechModelKeys
import org.autojs.plugin.speech.api.SpeechResultKeys

/**
 * Bundle encoding of the speech contract on the plugin side (`docs/dev/speech-plugin-protocol-v1.md`): every answer
 * and completion carries `contractVersion`, failures carry only `errorCode` and `errorMessage` (English, at most 4 KiB
 * of UTF-8), and calls that cannot answer with a Bundle throw `CODE: detail`.
 * zh-CN: 插件侧语音契约的 Bundle 编码 (`docs/dev/speech-plugin-protocol-v1.md`): 每个应答与完成回调都带 `contractVersion`, 失败只带
 * `errorCode` 与 `errorMessage` (英文, 不超过 4 KiB UTF-8), 无法以 Bundle 应答的调用抛出 `CODE: detail`.
 */
internal object SpeechBundles {

    /**
     * An answer stamped with [version], the version of its request (roadmap D136): 1 for the calls of contract version 1,
     * which hosts before version 2 accept only, 2 for the speaker calls.
     * zh-CN: 带 [version] 的应答, 即其请求的版本 (路线图 D136): 契约版本 1 的调用为 1 (版本 2 之前的宿主只接受它), 说话人调用为 2.
     */
    fun answer(version: Int = SpeechContract.CALL_VERSION_1, build: Bundle.() -> Unit = {}): Bundle = Bundle().apply {
        putInt(SpeechContract.KEY_CONTRACT_VERSION, version)
        build()
    }

    fun failure(code: String, message: String?, version: Int = SpeechContract.CALL_VERSION_1): Bundle = answer(version) {
        putString(SpeechContract.KEY_ERROR_CODE, code)
        putString(SpeechContract.KEY_ERROR_MESSAGE, bounded(message ?: code))
    }

    fun failure(error: SpeechException, version: Int = SpeechContract.CALL_VERSION_1): Bundle = failure(error.code, error.message, version)

    /** The exception a Binder call throws for [code] (decoded by the host's `SpeechErrorCodes.decode`). */
    fun thrown(code: String, message: String?): RuntimeException {
        val text = SpeechErrorCodes.encode(code, bounded(message ?: ""))
        return if (code == SpeechErrorCodes.INVALID_OPTIONS || code == SpeechErrorCodes.MODEL_MISSING) IllegalArgumentException(text) else IllegalStateException(text)
    }

    fun thrown(error: SpeechException): RuntimeException = thrown(error.code, error.message)

    /**
     * One model as `SpeechModelKeys`. The contract's `commercialUse` is a Boolean, so the catalog value `"unknown"`
     * reads as false, which also means "needs `acceptLicense`" (roadmap D11). [MODEL_UPDATE_AVAILABLE] and
     * [MODEL_LATEST_VERSION_CODE] are extras outside the contract (roadmap D166, D173).
     * zh-CN: 以 `SpeechModelKeys` 表示的单个模型. 契约中的 `commercialUse` 为布尔值, 目录取值 `"unknown"` 因此读作 false, 同样表示需要
     * `acceptLicense` (路线图 D11). [MODEL_UPDATE_AVAILABLE] 与 [MODEL_LATEST_VERSION_CODE] 是契约之外的附加字段 (路线图 D166, D173).
     */
    fun model(entry: ModelEntry): Bundle = Bundle().apply {
        putString(SpeechModelKeys.ID, entry.id)
        putString(SpeechModelKeys.KIND, entry.kind)
        putString(SpeechModelKeys.MODEL_TYPE, entry.modelType)
        putString(SpeechModelKeys.NAME, entry.name)
        putStringArray(SpeechModelKeys.LANGUAGES, entry.languages.toTypedArray())
        putLong(SpeechModelKeys.SIZE_BYTES, entry.sizeBytes)
        entry.installedBytes?.let { if (entry.installed) putLong(SpeechModelKeys.INSTALLED_BYTES, it) }
        putBoolean(SpeechModelKeys.INSTALLED, entry.installed)
        putBoolean(SpeechModelKeys.IS_DEFAULT, entry.isDefault)
        putBoolean(SpeechModelKeys.RECOMMENDED, entry.recommended)
        putInt(SpeechModelKeys.VERSION, entry.version)
        putBundle(SpeechModelKeys.LICENSE, Bundle().apply {
            putString(SpeechModelKeys.LICENSE_SPDX, entry.licenseSpdx)
            putBoolean(SpeechModelKeys.LICENSE_COMMERCIAL_USE, entry.commercialUse == CommercialUse.ALLOWED)
            entry.noticeUrl?.let { putString(SpeechModelKeys.LICENSE_NOTICE_URL, it) }
        })
        entry.speakers?.let { putInt(SpeechModelKeys.SPEAKERS, it) }
        entry.sampleRate?.let { putInt(SpeechModelKeys.SAMPLE_RATE, it) }
        putString(SpeechModelKeys.SOURCE, entry.source)
        putBoolean(MODEL_UPDATE_AVAILABLE, entry.update != null)
        putInt(MODEL_LATEST_VERSION_CODE, entry.latestVersion)
    }

    const val MODEL_UPDATE_AVAILABLE = "updateAvailable"
    const val MODEL_LATEST_VERSION_CODE = "latestVersionCode"

    /** Truncates to the protocol's message ceiling on a character boundary. zh-CN: 按协议上限在字符边界截断. */
    fun bounded(message: String): String {
        if (message.toByteArray(Charsets.UTF_8).size <= SpeechLimits.MAX_ERROR_MESSAGE_BYTES) return message
        var end = minOf(message.length, SpeechLimits.MAX_ERROR_MESSAGE_BYTES)
        while (end > 0 && message.substring(0, end).toByteArray(Charsets.UTF_8).size > SpeechLimits.MAX_ERROR_MESSAGE_BYTES - 3) end--
        if (end > 0 && message[end - 1].isHighSurrogate()) end--
        return message.substring(0, end) + "..."
    }

    // Session events (ISpeechSessionCallback / ISpeechWakeCallback) and recognition answers (roadmap P3).

    fun ready(sessionId: String, modelId: String, round: Int?, leaseId: String? = null): Bundle = answer {
        leaseId?.let { putString(SpeechResultKeys.LEASE_ID, it) }
        putString(SpeechResultKeys.SESSION_ID, sessionId)
        putString(SpeechResultKeys.MODEL_ID, modelId)
        round?.let { putInt(SpeechResultKeys.ROUND, it) }
    }

    fun partial(text: String, segmentIndex: Int): Bundle = answer {
        putString(SpeechResultKeys.TEXT, text)
        putInt(SpeechResultKeys.SEGMENT_INDEX, segmentIndex)
    }

    fun utterance(utterance: Utterance): Bundle = answer { putUtterance(utterance, withIndex = true) }

    fun activity(active: Boolean): Bundle = answer { putBoolean(SpeechResultKeys.ACTIVE, active) }

    fun end(reason: String, text: String?, round: Int?): Bundle = answer {
        putString(SpeechResultKeys.REASON, reason)
        text?.let { putString(SpeechResultKeys.TEXT, it) }
        round?.let { putInt(SpeechResultKeys.ROUND, it) }
    }

    /**
     * `paused` / `resumed` of a background wake session (contract version 3, roadmap D190): the [reason] is the category
     * of the session that paused it (`listen`, `wake`, `plugin`).
     * zh-CN: 后台唤醒会话的 `paused` / `resumed` (契约版本 3, 路线图 D190): [reason] 是使其暂停的会话类别 (`listen`, `wake`, `plugin`).
     */
    fun pause(reason: String): Bundle = answer(SpeechContract.CALL_VERSION_3) { putString(SpeechResultKeys.REASON, reason) }

    fun wake(keyword: String, score: Float, timestampMillis: Long, round: Int?): Bundle = answer {
        putString(SpeechResultKeys.KEYWORD, keyword)
        putFloat(SpeechResultKeys.SCORE, score)
        putLong(SpeechResultKeys.TIMESTAMP_MILLIS, timestampMillis)
        round?.let { putInt(SpeechResultKeys.ROUND, it) }
    }

    fun snapshot(sessionId: String, state: String, modelId: String?, text: String): Bundle = answer {
        putString(SpeechResultKeys.SESSION_ID, sessionId)
        putString(SpeechResultKeys.STATE, state)
        modelId?.let { putString(SpeechResultKeys.MODEL_ID, it) }
        putString(SpeechResultKeys.TEXT, text)
    }

    /**
     * A `recognizeFile` answer. When the segments would push it past `SpeechLimits.MAX_EVENT_BYTES`, their word
     * timestamps are left out first (roadmap D261), then their texts (the whole text stays); a warning says so.
     * zh-CN: `recognizeFile` 应答. 语音段会使其超过 `SpeechLimits.MAX_EVENT_BYTES` 时, 先省略各段的字词时间戳 (路线图 D261), 仍超过时再省略
     * 各段文本 (保留全文); 并给出警告.
     */
    fun transcript(result: FileTranscript): Bundle {
        fun build(withWords: Boolean, withSegmentText: Boolean, warnings: List<SpeechWarning>) = answer {
            putString(SpeechResultKeys.TEXT, result.text)
            putParcelableArrayList(SpeechResultKeys.SEGMENTS, ArrayList(result.segments.map { segment ->
                val kept = when {
                    !withSegmentText -> segment.copy(text = "", words = null)
                    !withWords -> segment.copy(words = null)
                    else -> segment
                }
                Bundle().apply { putUtterance(kept, withIndex = false) }
            }))
            result.language?.let { putString(SpeechResultKeys.LANGUAGE, it) }
            putLong(SpeechResultKeys.DURATION_MILLIS, result.durationMillis)
            putString(SpeechResultKeys.MODEL_ID, result.modelId)
            putParcelableArrayList(SpeechResultKeys.WARNINGS, ArrayList(warnings.map { problem(it.code, it.message) }))
        }
        val full = build(withWords = true, withSegmentText = true, result.warnings)
        if (parcelSize(full) <= SpeechLimits.MAX_EVENT_BYTES) return full
        var warnings = result.warnings
        if (result.segments.any { it.words != null }) {
            warnings = warnings + SpeechWarning(SpeechErrorCodes.LIMIT_EXCEEDED, "Word timestamps were left out to keep the answer below ${SpeechLimits.MAX_EVENT_BYTES} bytes")
            val noWords = build(withWords = false, withSegmentText = true, warnings)
            if (parcelSize(noWords) <= SpeechLimits.MAX_EVENT_BYTES) return noWords
        }
        val notice = SpeechWarning(SpeechErrorCodes.LIMIT_EXCEEDED, "Segment texts were left out to keep the answer below ${SpeechLimits.MAX_EVENT_BYTES} bytes")
        return build(withWords = false, withSegmentText = false, warnings + notice)
    }

    fun voiceActivity(result: VoiceActivity): Bundle = answer {
        putParcelableArrayList(SpeechResultKeys.SEGMENTS, ArrayList(result.segments.map { (start, end) ->
            Bundle().apply {
                putLong(SpeechResultKeys.START_MILLIS, start)
                putLong(SpeechResultKeys.END_MILLIS, end)
            }
        }))
        putLong(SpeechResultKeys.DURATION_MILLIS, result.durationMillis)
    }

    // Speakers (contract version 2, roadmap D132 - D134): names, scores, thresholds and counts, never an embedding.

    fun enrollment(result: SpeakerRecognition.Enrollment): Bundle = answer(SpeechContract.CALL_VERSION_2) {
        putString(SpeechResultKeys.NAME, result.voiceprint.name)
        putInt(SpeechResultKeys.SAMPLES, result.voiceprint.samples)
        putLong(SpeechResultKeys.DURATION_MILLIS, result.speechMillis)
        putString(SpeechResultKeys.MODEL_ID, result.voiceprint.modelId)
    }

    /**
     * `verifySpeaker`, or with [identify] `identifySpeaker`: its `name` only when the best score reached the threshold,
     * and `candidates`.
     * zh-CN: `verifySpeaker` 的应答; [identify] 时为 `identifySpeaker` 的应答: 最高分达到阈值时才带 `name`, 并带 `candidates`.
     */
    fun speakerMatch(match: SpeakerMatch, identify: Boolean): Bundle = answer(SpeechContract.CALL_VERSION_2) {
        match.best?.let { best ->
            if (!identify || match.matched) putString(SpeechResultKeys.NAME, best.name)
            putFloat(SpeechResultKeys.SCORE, best.score.toFloat())
        }
        putBoolean(SpeechResultKeys.MATCHED, match.matched)
        putFloat(SpeechResultKeys.THRESHOLD, match.threshold.toFloat())
        putString(SpeechResultKeys.MODEL_ID, match.modelId)
        if (identify) {
            putParcelableArrayList(SpeechResultKeys.CANDIDATES, ArrayList(match.candidates.map { candidate ->
                Bundle().apply {
                    putString(SpeechResultKeys.NAME, candidate.name)
                    putFloat(SpeechResultKeys.SCORE, candidate.score.toFloat())
                }
            }))
        }
    }

    fun speakers(voiceprints: List<Voiceprint>): Bundle = answer(SpeechContract.CALL_VERSION_2) {
        putParcelableArrayList(SpeechResultKeys.SPEAKERS, ArrayList(voiceprints.take(SpeechLimits.MAX_SPEAKERS).map { voiceprint ->
            Bundle().apply {
                putString(SpeechResultKeys.NAME, voiceprint.name)
                putInt(SpeechResultKeys.SAMPLES, voiceprint.samples)
                putLong(SpeechResultKeys.UPDATED_AT, voiceprint.updatedAt)
                putString(SpeechResultKeys.MODEL_ID, voiceprint.modelId)
            }
        }))
    }

    // Offline analyses (contract version 2, roadmap D147 - D151): long lists as parallel arrays.

    fun diarization(result: Diarization): Bundle = answer(SpeechContract.CALL_VERSION_2) {
        putLongArray(SpeechResultKeys.SEGMENT_STARTS, LongArray(result.turns.size) { result.turns[it].startMillis })
        putLongArray(SpeechResultKeys.SEGMENT_ENDS, LongArray(result.turns.size) { result.turns[it].endMillis })
        putIntArray(SpeechResultKeys.SEGMENT_SPEAKERS, IntArray(result.turns.size) { result.turns[it].speaker })
        putInt(SpeechResultKeys.SPEAKER_COUNT, result.speakers)
        putLong(SpeechResultKeys.DURATION_MILLIS, result.durationMillis)
        putString(SpeechResultKeys.MODEL_ID, result.modelId)
        result.names?.let { names ->
            putParcelableArrayList(SpeechResultKeys.NAMES, ArrayList(names.map { name ->
                Bundle().apply {
                    putInt(SpeechResultKeys.SPEAKER, name.speaker)
                    name.name?.let { putString(SpeechResultKeys.NAME, it) }
                    name.score?.let { putFloat(SpeechResultKeys.SCORE, it.toFloat()) }
                }
            }))
        }
    }

    fun language(result: LanguageResult): Bundle = answer(SpeechContract.CALL_VERSION_2) {
        putString(SpeechResultKeys.LANGUAGE, result.language)
        putParcelableArrayList(SpeechResultKeys.CANDIDATES, ArrayList(result.candidates.map { (language, score) ->
            Bundle().apply {
                putString(SpeechResultKeys.LANGUAGE, language)
                putFloat(SpeechResultKeys.SCORE, score)
            }
        }))
        putParcelableArrayList(SpeechResultKeys.SEGMENTS, ArrayList(result.segments.map { segment ->
            Bundle().apply {
                putLong(SpeechResultKeys.START_MILLIS, segment.startMillis)
                putLong(SpeechResultKeys.END_MILLIS, segment.endMillis)
                putString(SpeechResultKeys.LANGUAGE, segment.language)
            }
        }))
        putLong(SpeechResultKeys.DURATION_MILLIS, result.durationMillis)
        putString(SpeechResultKeys.MODEL_ID, result.modelId)
    }

    fun tags(result: TagResult): Bundle = answer(SpeechContract.CALL_VERSION_2) {
        putParcelableArrayList(SpeechResultKeys.LABELS, ArrayList(result.labels.map { tag ->
            Bundle().apply {
                putString(SpeechResultKeys.LABEL, tag.label.name)
                putString(SpeechResultKeys.MID, tag.label.mid)
                putFloat(SpeechResultKeys.SCORE, tag.score)
                putLong(SpeechResultKeys.START_MILLIS, tag.startMillis)
                putLong(SpeechResultKeys.END_MILLIS, tag.endMillis)
            }
        }))
        result.timeline?.let { windows ->
            // The labels the timeline uses, each once, in order of first use.
            val used = LinkedHashMap<Int, Int>()
            val positions = IntArray(windows.size * result.topK)
            val scores = FloatArray(windows.size * result.topK)
            windows.forEachIndexed { i, window ->
                // A window answers topK labels; with fewer labels in the model the rest repeat the last one at score 0.
                for (j in 0 until result.topK) {
                    val pair = window.labels.getOrNull(j)
                    val label = pair?.first ?: window.labels.last().first
                    positions[i * result.topK + j] = used.getOrPut(label.index) { used.size }
                    scores[i * result.topK + j] = pair?.second ?: 0f
                }
            }
            val labels = used.keys.map { index -> windows.asSequence().flatMap { it.labels.asSequence() }.first { it.first.index == index }.first }
            putLongArray(SpeechResultKeys.TIMELINE_STARTS, LongArray(windows.size) { windows[it].startMillis })
            putLongArray(SpeechResultKeys.TIMELINE_ENDS, LongArray(windows.size) { windows[it].endMillis })
            putInt(SpeechResultKeys.TIMELINE_TOP_K, result.topK)
            putIntArray(SpeechResultKeys.TIMELINE_LABELS, positions)
            putFloatArray(SpeechResultKeys.TIMELINE_SCORES, scores)
            putStringArray(SpeechResultKeys.LABEL_NAMES, labels.map { it.name }.toTypedArray())
            putStringArray(SpeechResultKeys.LABEL_MIDS, labels.map { it.mid }.toTypedArray())
        }
        putLong(SpeechResultKeys.DURATION_MILLIS, result.durationMillis)
        putString(SpeechResultKeys.MODEL_ID, result.modelId)
    }

    /** A warning or error Bundle (`errorCode`, `errorMessage`). zh-CN: 警告或错误 Bundle (`errorCode`, `errorMessage`). */
    fun problem(code: String, message: String?): Bundle = answer {
        putString(SpeechContract.KEY_ERROR_CODE, code)
        putString(SpeechContract.KEY_ERROR_MESSAGE, bounded(message ?: code))
    }

    fun parcelSize(bundle: Bundle): Int {
        val parcel = Parcel.obtain()
        return try {
            bundle.writeToParcel(parcel, 0)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }

    private fun Bundle.putUtterance(utterance: Utterance, withIndex: Boolean) {
        putString(SpeechResultKeys.TEXT, utterance.text)
        if (withIndex) putInt(SpeechResultKeys.SEGMENT_INDEX, utterance.segmentIndex)
        putLong(SpeechResultKeys.START_MILLIS, utterance.startMillis)
        putLong(SpeechResultKeys.END_MILLIS, utterance.endMillis)
        utterance.language?.let { putString(SpeechResultKeys.LANGUAGE, it) }
        if (utterance.emotion != null || utterance.event != null) {
            putBundle(SpeechResultKeys.TAGS, Bundle().apply {
                utterance.emotion?.let { putString(SpeechResultKeys.TAG_EMOTION, it) }
                utterance.event?.let { putString(SpeechResultKeys.TAG_EVENT, it) }
            })
        }
        // Word timestamps (roadmap D262): offsets into the text and two millisecond arrays, only for a text.
        val words = utterance.words
        if (!words.isNullOrEmpty() && utterance.text.isNotEmpty()) {
            putIntArray(SpeechResultKeys.WORD_OFFSETS, IntArray(words.size) { words[it].offset })
            putLongArray(SpeechResultKeys.WORD_STARTS, LongArray(words.size) { words[it].startMillis })
            putLongArray(SpeechResultKeys.WORD_ENDS, LongArray(words.size) { words[it].endMillis })
        }
    }
}

/**
 * A request Bundle as [OptionSource]: nested Bundles and lists of Bundles are wrapped the same way.
 * zh-CN: 作为 [OptionSource] 的请求 Bundle: 嵌套 Bundle 与 Bundle 列表同样包装.
 */
internal class BundleOptionSource(private val bundle: Bundle) : OptionSource {
    override fun has(key: String): Boolean = bundle.containsKey(key)

    override fun value(key: String): Any? {
        @Suppress("DEPRECATION")
        return when (val value = bundle.get(key)) {
            is Bundle -> BundleOptionSource(value)
            is List<*> -> value.map { item -> if (item is Bundle) BundleOptionSource(item) else item }
            else -> value
        }
    }
}
