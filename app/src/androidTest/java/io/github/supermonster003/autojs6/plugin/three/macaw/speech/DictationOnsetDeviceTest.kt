package io.github.supermonster003.autojs6.plugin.three.macaw.speech

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognizerIntent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.SpeechException
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioCaptures
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.MicrophoneSource
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.service.SpeechModels
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.voice.VoiceInputActivity
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.voice.VoiceInputComponent
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechOptionKeys
import org.autojs.plugin.speech.api.SpeechResultKeys
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.log10
import kotlin.math.max

/**
 * The first word of an offline dictation (roadmap P13.1, run by `.python/device_onset_run.py`, opt-in
 * `-e macawOnset true`): the twelve short Chinese commands of `androidTest/assets/onset-audio/` (locked in
 * `locks/onset-test-audio.lock`, speech from 0.3 s), all starting with a weak or no initial, recognized by SenseVoice.
 * - [fileRecognitionKeepsTheFirstWord]: no microphone, no sound. Every recording at the peak levels of `macawOnsetLevels`
 *   (dBFS, default -3, -36 and -40) over a fixed noise floor of -62 dBFS, through `recognizeFile` with and without the
 *   VAD; `detectVoice` gives the first segment's start against the known onset. The VAD path must lose no leading
 *   character at any level.
 * - [sessionDictationKeepsTheFirstWord] and [sheetKeepsTheFirstWord] (also `-e macawOnsetAcoustic true`): the
 *   recordings through the phone speaker, scaled by `macawOnsetGain` dB (default 0; the speaker sits next to the
 *   microphone, so -30 dB is a talker at arm's length), `macawOnsetPlays` times (default 12), `macawOnsetDelay` ms (default 500) after
 *   the microphone delivered its first frame, as a person who waits for the microphone indicator: a client session
 *   (`openSession`, as 3-Stone AI and scripts open it; it records after `ready`) and the voice input sheet. The microphone
 *   is wrapped by a tee through [AudioCaptures.override] that keeps the recorded audio, for the speech level, the onset in
 *   the recording and (session) the start of the final against it; `macawOnsetDump true` also writes each recording
 *   to `files/onset/`. Each play must keep its first word.
 * Results go to `files/onset/results.jsonl` of the plugin's external files (one JSON object per play; the reference's lost
 * characters, never the recognized text in logcat), since ColorOS drops bursts of log lines.
 * zh-CN: 离线听写的第一个词 (路线图 P13.1, 由 `.python/device_onset_run.py` 运行, 需显式开启 `-e macawOnset true`): `androidTest/assets/onset-audio/`
 * 的 12 句中文短指令 (锁定于 `locks/onset-test-audio.lock`, 语音从 0.3 秒开始), 都以弱声母或零声母开头, 由 SenseVoice 识别.
 * [fileRecognitionKeepsTheFirstWord]: 不用麦克风, 不出声: 每段录音按 `macawOnsetLevels` 的峰值电平 (dBFS, 默认 -3, -36, -40) 叠加 -62 dBFS
 * 的固定底噪, 分别开与关 VAD 经 `recognizeFile` 识别; `detectVoice` 给出首段起点与已知起音之差. VAD 路径在任何电平下都不得丢开头的字.
 * [sessionDictationKeepsTheFirstWord] 与 [sheetKeepsTheFirstWord] (另需 `-e macawOnsetAcoustic true`): 经手机扬声器播放按 `macawOnsetGain` dB 缩放的录音
 * (默认 0; 扬声器就在麦克风旁边, -30 dB 约为一臂之外的说话人) `macawOnsetPlays` 次
 * (默认 12), 在麦克风送出第一帧之后 `macawOnsetDelay` 毫秒 (默认 500) 开始, 如同等麦克风指示亮了才开口的人: 客户端会话 (`openSession`, 与 3-Stone AI
 * 和脚本相同, 在 `ready` 之后录音) 与语音输入弹层. 麦克风经 [AudioCaptures.override] 包一层分流, 保留录到的音频, 用于计算语音电平, 录音里的起音以及
 * (会话) final 起点与它之差; `macawOnsetDump true` 时另把每次录音写到 `files/onset/`. 每次播放都要保留第一个词. 结果写到插件外部文件
 * `files/onset/results.jsonl` (每次播放一个 JSON 对象; 只记参考文本中丢失的字, logcat 不记识别文本), 因为 ColorOS 会丢弃连发的日志行.
 */
@RunWith(AndroidJUnit4::class)
class DictationOnsetDeviceTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val folder: File get() = File(context.getExternalFilesDir(null), "onset").apply { mkdirs() }
    private val plays: Int get() = SpeechDevice.argument("macawOnsetPlays")?.toInt() ?: 12
    private val delay: Long get() = SpeechDevice.argument("macawOnsetDelay")?.toLong() ?: 500L
    private val dump: Boolean get() = SpeechDevice.argument("macawOnsetDump") == "true"
    private val tag: String get() = SpeechDevice.argument("macawOnsetTag") ?: "run"

    /** Played recordings are scaled by this many dB: a quieter or farther talker at the same media volume. zh-CN: 播放的录音按此 dB 缩放: 同一媒体音量下更轻或更远的说话人. */
    private val gain: Double get() = SpeechDevice.argument("macawOnsetGain")?.toDouble() ?: 0.0

    @Before
    fun prerequisites() {
        assumeTrue("opt-in: -e macawOnset true", SpeechDevice.argument("macawOnset") == "true")
        assumeTrue("SenseVoice is installed", SpeechDevice.installed(SpeechDevice.SENSE_VOICE))
    }

    @After
    fun restore() {
        AudioCaptures.override = null
    }

    @Test
    fun fileRecognitionKeepsTheFirstWord() {
        val levels = (SpeechDevice.argument("macawOnsetLevels") ?: "-3,-36,-40").split(',').map { it.trim().toDouble() }
        val lost = HashMap<String, Int>()
        for (level in levels) {
            for (recording in RECORDINGS) {
                val samples = shaped(SpeechDevice.samples(recording.asset), level)
                val file = File(context.cacheDir, "device-test/onset-level.wav").also { SpeechDevice.writeWav(it, samples) }
                val voice = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { SpeechDevice.plugin.detectVoice(it, SpeechDevice.request()) }
                val firstStart = voice.getParcelableArrayList<Bundle>(SpeechResultKeys.SEGMENTS).orEmpty().firstOrNull()?.getLong(SpeechResultKeys.START_MILLIS)
                for (vad in listOf(true, false)) {
                    val answer = SpeechDevice.recognize(file, SpeechDevice.request {
                        putString(SpeechOptionKeys.MODEL, SpeechDevice.SENSE_VOICE)
                        putBoolean(SpeechOptionKeys.VAD, vad)
                    })
                    val text = answer.getString(SpeechResultKeys.TEXT).orEmpty()
                    val deleted = Onset.leadingDeletions(recording.text, text)
                    if (vad) lost.merge("level ${level.toInt()}", deleted.length) { a, b -> a + b }
                    record(JSONObject().apply {
                        put("mode", if (vad) "file-vad" else "file-whole")
                        put("recording", recording.name)
                        put("level", level)
                        put("lost", deleted)
                        put("cer", SpeechDevice.cer(recording.text, text))
                        put("segmentStartMs", firstStart?.minus(SPEECH_START_MILLIS) ?: JSONObject.NULL)
                        put("text", text)
                    })
                }
            }
        }
        SpeechDevice.log("onset file lost characters with the VAD: $lost")
        lost.forEach { (level, count) -> assertEquals("leading characters lost by the VAD path at $level dBFS", 0, count) }
    }

    @Test
    fun sessionDictationKeepsTheFirstWord() {
        assumeAcoustic()
        var lostPlays = 0
        repeat(plays) { round ->
            val recording = forRound(round)
            val tee = Tee().also { it.install() }
            val events = SpeechDevice.Events()
            val session = SpeechDevice.plugin.openSession(SpeechDevice.request {
                putString(SpeechOptionKeys.MODEL, SpeechDevice.SENSE_VOICE)
                putBoolean(SpeechOptionKeys.VAD, true)
                putLong(SpeechOptionKeys.SILENCE_END_MILLIS, 1200)
                putLong(SpeechOptionKeys.TIMEOUT_MILLIS, 8000)
                putLong(SpeechOptionKeys.MAX_DURATION_MILLIS, 60_000)
            }, events)
            val opened = SystemClock.elapsedRealtime()
            assertTrue("ready", events.ready.await(30, TimeUnit.SECONDS))
            val readyAt = SystemClock.elapsedRealtime()
            val first = tee.awaitFirst(10_000)
            Thread.sleep(delay)
            val played = play(recording.asset)
            val playStart = SystemClock.elapsedRealtime()
            awaitPlayback(played)
            val playEnd = SystemClock.elapsedRealtime()
            val finalAt = awaitFinal(events, 15_000)
            runCatching { session.finish() }
            assertTrue("end", events.awaitEnd(20))
            AudioCaptures.override = null
            val text = events.finals().joinToString("")
            val deleted = Onset.leadingDeletions(recording.text, text)
            if (deleted.isNotEmpty()) lostPlays++
            val finalStart = events.bundles.firstOrNull { it.first == "final" }?.second?.getLong(SpeechResultKeys.START_MILLIS)
            val level = tee.level(playStart)
            record(JSONObject().apply {
                put("mode", "session")
                put("tag", tag)
                put("round", round)
                put("recording", recording.name)
                put("delayMs", delay)
                put("gainDb", gain)
                put("lost", deleted)
                put("cer", SpeechDevice.cer(recording.text, text))
                put("readyAfterOpenMs", readyAt - opened)
                put("firstAudioAfterReadyMs", first?.minus(readyAt) ?: JSONObject.NULL)
                put("finalAfterPlaybackMs", finalAt?.minus(playEnd) ?: JSONObject.NULL)
                put("speechPeakDb", level.peakDb)
                put("floorDb", level.floorDb)
                put("onsetInRecordingMs", level.onsetMillis ?: JSONObject.NULL)
                put("finalStartMinusOnsetMs", if (finalStart != null && level.onsetMillis != null) finalStart - level.onsetMillis else JSONObject.NULL)
                put("text", text)
            })
            if (dump) SpeechDevice.writeWav(File(folder, "$tag-session-$round.wav"), tee.samples())
            Thread.sleep(PAUSE_MILLIS)
        }
        SpeechDevice.log("onset session plays=$plays lost=$lostPlays")
        assertEquals("plays that lost their first word", 0, lostPlays)
    }

    @Test
    fun sheetKeepsTheFirstWord() {
        assumeAcoustic()
        VoiceInputComponent.setEnabled(context, true)
        val store = SpeechModels.get(context).store
        val previous = store.defaults()[SpeechContract.KIND_ASR]
        store.setDefault(SpeechContract.KIND_ASR, SpeechDevice.SENSE_VOICE)
        var lostPlays = 0
        try {
            repeat(plays) { round ->
                val recording = forRound(round)
                val tee = Tee().also { it.install() }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .setClassName(context, VoiceInputActivity::class.java.name)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                val opened = SystemClock.elapsedRealtime()
                var playEnd = 0L
                var listeningAt = 0L
                var first: Long? = null
                var playStart = 0L
                // The sheet delivers its result as it finishes; ActivityScenario only hands it over once the window is gone.
                var finishingAt = 0L
                val application = context.applicationContext as Application
                val watch = object : Application.ActivityLifecycleCallbacks {
                    override fun onActivityPaused(activity: Activity) {
                        if (activity is VoiceInputActivity && activity.isFinishing && finishingAt == 0L) finishingAt = SystemClock.elapsedRealtime()
                    }

                    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
                    override fun onActivityStarted(activity: Activity) = Unit
                    override fun onActivityResumed(activity: Activity) = Unit
                    override fun onActivityStopped(activity: Activity) = Unit
                    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
                    override fun onActivityDestroyed(activity: Activity) = Unit
                }
                application.registerActivityLifecycleCallbacks(watch)
                val result = try { ActivityScenario.launchActivityForResult<VoiceInputActivity>(intent).use { scenario ->
                    compose.waitUntil(30_000) { stateText() in AssistantDevice.listeningTexts() }
                    listeningAt = SystemClock.elapsedRealtime()
                    first = tee.awaitFirst(10_000)
                    Thread.sleep(delay)
                    val played = play(recording.asset)
                    playStart = SystemClock.elapsedRealtime()
                    awaitPlayback(played)
                    playEnd = SystemClock.elapsedRealtime()
                    scenario.result
                } } finally {
                    application.unregisterActivityLifecycleCallbacks(watch)
                }
                val resultAt = if (finishingAt > 0) finishingAt else SystemClock.elapsedRealtime()
                AudioCaptures.override = null
                val text = if (result.resultCode == Activity.RESULT_OK) result.resultData?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty() else ""
                val deleted = Onset.leadingDeletions(recording.text, text)
                if (deleted.isNotEmpty()) lostPlays++
                val level = tee.level(playStart)
                record(JSONObject().apply {
                    put("mode", "sheet")
                    put("tag", tag)
                    put("round", round)
                    put("recording", recording.name)
                    put("delayMs", delay)
                    put("gainDb", gain)
                    put("resultCode", result.resultCode)
                    put("lost", deleted)
                    put("cer", SpeechDevice.cer(recording.text, text))
                    put("listeningAfterOpenMs", listeningAt - opened)
                    put("firstAudioBeforeListeningMs", first?.let { listeningAt - it } ?: JSONObject.NULL)
                    put("resultAfterPlaybackMs", resultAt - playEnd)
                    put("speechPeakDb", level.peakDb)
                    put("floorDb", level.floorDb)
                    put("onsetInRecordingMs", level.onsetMillis ?: JSONObject.NULL)
                    put("text", text)
                })
                if (dump) SpeechDevice.writeWav(File(folder, "$tag-sheet-$round.wav"), tee.samples())
                Thread.sleep(PAUSE_MILLIS)
            }
        } finally {
            store.setDefault(SpeechContract.KIND_ASR, previous)
        }
        SpeechDevice.log("onset sheet plays=$plays lost=$lostPlays")
        assertEquals("plays that lost their first word", 0, lostPlays)
    }

    private fun assumeAcoustic() {
        assumeTrue("opt-in: -e macawOnsetAcoustic true (plays through the speaker)", SpeechDevice.argument("macawOnsetAcoustic") == "true")
        assumeTrue("RECORD_AUDIO is granted by the maintainer", context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }

    private fun record(line: JSONObject) {
        File(folder, "results.jsonl").appendText(line.toString() + "\n")
    }

    private fun stateText(): String? = compose.onAllNodes(hasTestTag("macaw.voice.state"), useUnmergedTree = true).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }

    private fun awaitFinal(events: SpeechDevice.Events, millis: Long): Long? {
        val deadline = SystemClock.elapsedRealtime() + millis
        while (SystemClock.elapsedRealtime() < deadline) {
            synchronized(events.log) { events.log.firstOrNull { it.second == "final" }?.let { return it.first / 1_000_000 } }
            if (events.ended.count == 0L) return null
            Thread.sleep(20)
        }
        return null
    }

    /** A recording scaled to [peakDb] over the fixed noise floor. zh-CN: 缩放到 [peakDb] 并叠加固定底噪的录音. */
    private fun shaped(samples: FloatArray, peakDb: Double): FloatArray {
        val peak = samples.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6f)
        val scale = (Math.pow(10.0, peakDb / 20) / peak).toFloat()
        val noise = Math.pow(10.0, NOISE_DB / 20).toFloat()
        var seed = 12345L
        return FloatArray(samples.size) { index ->
            // A fixed linear congruential sequence: the same noise on every device and run.
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            val uniform = ((seed ushr 11).toDouble() / (1L shl 53)).toFloat() * 2 - 1
            samples[index] * scale + uniform * noise * 1.732f
        }
    }

    private fun play(asset: String): Pair<MediaPlayer, CountDownLatch> {
        val file = File(context.cacheDir, "device-test/onset-play.wav")
        val scale = Math.pow(10.0, gain / 20).toFloat()
        SpeechDevice.writeWav(file, SpeechDevice.samples(asset).let { samples -> FloatArray(samples.size) { samples[it] * scale } })
        val done = CountDownLatch(1)
        val player = MediaPlayer()
        instrumentation.runOnMainSync {
            player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener { done.countDown() }
            player.prepare()
            player.start()
        }
        return player to done
    }

    private fun awaitPlayback(playback: Pair<MediaPlayer, CountDownLatch>) {
        try {
            assertTrue(playback.second.await(60, TimeUnit.SECONDS))
        } finally {
            instrumentation.runOnMainSync { playback.first.release() }
        }
    }

    /** Keeps the microphone audio of one session. zh-CN: 保留一个会话的麦克风音频. */
    private class Tee {
        private val chunks = ArrayList<FloatArray>()
        private val firstFrame = CountDownLatch(1)

        @Volatile
        private var firstAt: Long? = null

        fun install() {
            AudioCaptures.override = { listener ->
                MicrophoneSource(object : MicrophoneSource.Listener {
                    override fun onAudio(samples: FloatArray) {
                        if (firstAt == null) {
                            firstAt = SystemClock.elapsedRealtime()
                            firstFrame.countDown()
                        }
                        synchronized(chunks) { chunks += samples.copyOf() }
                        listener.onAudio(samples)
                    }

                    override fun onSilenced(silenced: Boolean) = listener.onSilenced(silenced)

                    override fun onFailure(error: SpeechException) = listener.onFailure(error)
                })
            }
        }

        fun awaitFirst(millis: Long): Long? = if (firstFrame.await(millis, TimeUnit.MILLISECONDS)) firstAt else null

        fun samples(): FloatArray = synchronized(chunks) {
            val out = FloatArray(chunks.sumOf { it.size })
            var offset = 0
            chunks.forEach { System.arraycopy(it, 0, out, offset, it.size); offset += it.size }
            out
        }

        /**
         * The speech level after [playStart] (elapsed realtime): the room's floor is the median 10 ms level before the
         * playback, the onset the first 10 ms frame 12 dB over it (and within 35 dB of the peak).
         * zh-CN: [playStart] (开机时间) 之后的语音电平: 房间底噪取播放前 10 ms 电平的中位数, 起音为第一个高出底噪 12 dB (且距峰值 35 dB 以内) 的 10 ms 帧.
         */
        fun level(playStart: Long): Level {
            val audio = samples()
            val start = firstAt ?: return Level(Double.NaN, Double.NaN, null)
            val frame = 160
            val db = DoubleArray(audio.size / frame) { index ->
                var sum = 0.0
                for (i in index * frame until (index + 1) * frame) sum += audio[i] * audio[i]
                10 * log10(sum / frame + 1e-12)
            }
            val playFrame = ((playStart - start) * 16 / frame).toInt().coerceIn(0, db.size)
            val before = db.copyOfRange(0, playFrame).sorted()
            val floor = if (before.isEmpty()) -90.0 else before[before.size / 2]
            val after = db.copyOfRange(playFrame, db.size)
            val peak = audio.copyOfRange(playFrame * frame, audio.size).maxOfOrNull { kotlin.math.abs(it.toDouble()) }?.let { 20 * log10(it + 1e-9) } ?: Double.NaN
            val loudest = after.maxOrNull() ?: Double.NaN
            val threshold = max(floor + 12, loudest - 35)
            val onset = after.indexOfFirst { it > threshold }.takeIf { it >= 0 }?.let { (playFrame + it) * 10L }
            return Level(peak, floor, onset)
        }

        class Level(val peakDb: Double, val floorDb: Double, val onsetMillis: Long?)
    }

    class Recording(val name: String, val text: String) {
        val asset: String get() = "onset-audio/$name.wav"
    }

    private companion object {
        const val NOISE_DB = -62.0
        const val SPEECH_START_MILLIS = 300L
        const val PAUSE_MILLIS = 1500L

        /** The texts of `.python/generate_onset_test_audio.py`, in file order. zh-CN: 与生成脚本相同的文本, 按文件顺序. */
        val TEXTS = listOf(
            "返回测试", "从一数到二十", "我想听音乐", "一会儿提醒我", "发个消息给妈妈", "耳机连上了吗",
            "熄灭屏幕", "有什么新闻", "安静模式", "搜索附近的餐厅", "完成了吗", "延长五分钟",
        )

        val VOICES = listOf("ka", "kb", "ma")

        /** Every recording, voice by voice. zh-CN: 全部录音, 按音色排列. */
        val RECORDINGS: List<Recording> = VOICES.flatMap { voice -> TEXTS.indices.map { index -> recording(voice, index) } }

        private fun recording(voice: String, index: Int) = Recording("onset-$voice-%02d".format(index + 1), TEXTS[index])

        /** Play [round] says command round % 12 in a voice that moves on every round. zh-CN: 第 [round] 次播放第 round % 12 条指令, 音色每次轮换. */
        fun forRound(round: Int): Recording = (round % TEXTS.size).let { index -> recording(VOICES[(index + round / TEXTS.size) % VOICES.size], index) }
    }
}

/**
 * Leading characters of a reference that a hypothesis lost: the deletions at the start of a Levenshtein alignment (letters
 * and digits only; a substituted first character is a recognition error, not a lost onset).
 * zh-CN: 假设文本丢掉的参考文本开头字符: Levenshtein 对齐开头处的删除 (只比较字母与数字; 首字被替换属识别错误, 不算丢失起音).
 */
internal object Onset {
    fun leadingDeletions(reference: String, hypothesis: String): String {
        val r = reference.filter { it.isLetterOrDigit() }
        val h = hypothesis.filter { it.isLetterOrDigit() }
        val d = Array(r.length + 1) { IntArray(h.length + 1) }
        for (i in 0..r.length) d[i][0] = i
        for (j in 0..h.length) d[0][j] = j
        for (i in 1..r.length) for (j in 1..h.length) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (r[i - 1] == h[j - 1]) 0 else 1)
        }
        // Walk back preferring matches and substitutions, then collect the deletions before the first aligned pair.
        var i = r.length
        var j = h.length
        val path = ArrayList<Char>()
        while (i > 0 || j > 0) {
            when {
                i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + if (r[i - 1] == h[j - 1]) 0 else 1 -> { path += 'M'; i--; j-- }
                i > 0 && d[i][j] == d[i - 1][j] + 1 -> { path += 'D'; i-- }
                else -> { path += 'I'; j-- }
            }
        }
        path.reverse()
        val lost = StringBuilder()
        var index = 0
        for (step in path) {
            when (step) {
                'D' -> lost.append(r[index++])
                'I' -> Unit
                else -> break
            }
        }
        return lost.toString()
    }
}
