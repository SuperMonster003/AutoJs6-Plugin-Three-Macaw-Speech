package io.github.supermonster003.autojs6.plugin.three.macaw.speech

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.service.SpeechPluginBinder
import org.autojs.plugin.speech.api.ISpeechSession
import org.autojs.plugin.speech.api.ISpeechSessionCallback
import org.autojs.plugin.speech.api.ISpeechWakeCallback
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechOptionKeys
import org.autojs.plugin.speech.api.SpeechResultKeys
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The evaluation gate of roadmap P15.4.1: what happens when another app records while the plugin holds the microphone,
 * and the other way round, measured with [RivalRecorderActivity] (the test APK in its own process and UID). It records
 * (a) whether the rival hears sound while a background wake session runs, and what the wake session reports; what a
 * listen session and a wake session opened while the rival records report (silence or a failed start, and which code);
 * what a running listen session reports when the rival starts; and (b) whether `registerAudioRecordingCallback` and
 * `getActiveRecordingConfigurations` (polled every 20 ms) show the rival's session appear and disappear within one
 * second, in 20 cycles while the plugin records and 20 while it does not, and whether the plugin's own sessions can be
 * told apart by their audio session id (other apps' configurations are anonymized). It never fails on a measurement:
 * the numbers go to `files/mic-contention/report.json` of the plugin and to the `MacawDeviceRun` log, and
 * `.python/device_mic_contention.py` prints them. Runs only with `-e macawContention true`; the plugin must hold
 * `RECORD_AUDIO` (granted by the maintainer) and the wake word and streaming models must be installed; the test package
 * gets `RECORD_AUDIO` through `pm grant`.
 * zh-CN: 路线图 P15.4.1 的评估门: 插件占着麦克风时另一个应用录音会怎样, 以及反过来, 用 [RivalRecorderActivity] (测试 APK, 自己的进程与 UID) 测量.
 * 记录 (a) 后台唤醒会话运行时对方能否录到声音, 唤醒会话报告什么; 对方录音时打开的听写会话与唤醒会话报告什么 (静音还是开麦失败, 哪个 code); 对方开始
 * 录音时正在进行的听写会话报告什么; (b) `registerAudioRecordingCallback` 与 `getActiveRecordingConfigurations` (每 20 ms 轮询一次) 能否在 1 秒内
 * 看到对方会话的出现与消失, 插件录音时与不录音时各 20 次, 以及能否凭音频会话 id 把插件自己的会话分开 (其他应用的配置是匿名的). 测量结果从不判为
 * 失败: 数字写入插件的 `files/mic-contention/report.json` 与 `MacawDeviceRun` 日志, 由 `.python/device_mic_contention.py` 打印. 只在
 * `-e macawContention true` 时运行; 插件须已有 `RECORD_AUDIO` (由维护者授予), 须已安装唤醒词与流式模型; 测试包的 `RECORD_AUDIO` 经 `pm grant` 授予.
 */
@RunWith(AndroidJUnit4::class)
class MicrophoneContentionProbeTest {

    private val context get() = SpeechDevice.context
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val audio by lazy { context.getSystemService(AudioManager::class.java) }
    private val testPackage get() = instrumentation.context.packageName
    private val origin = SystemClock.elapsedRealtime()

    @Before
    fun prerequisites() {
        assumeTrue("pass -e macawContention true", SpeechDevice.argument("macawContention") == "true")
        assumeTrue(
            "the plugin needs RECORD_AUDIO (granted by the maintainer)",
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
        assumeTrue("install the wake word and streaming models first", SpeechDevice.installed(SpeechDevice.KWS) && SpeechDevice.installed(SpeechDevice.STREAMING))
        shell("pm grant $testPackage ${Manifest.permission.RECORD_AUDIO}")
    }

    @Test
    fun probe() {
        val report = JSONObject()
            .put("sdk", Build.VERSION.SDK_INT)
            .put("manufacturer", Build.MANUFACTURER)
            .put("model", Build.MODEL)
            .put("incremental", Build.VERSION.INCREMENTAL)
        val runs = SpeechDevice.argument("macawContentionRuns")?.toIntOrNull()?.coerceIn(1, 50) ?: DETECTION_RUNS
        ContentionMonitor(audio).use { monitor ->
            ContentionRival(context, testPackage, ::shell).use { rival ->
                report.put("baselineSessions", JSONArray(monitor.current().sorted()))
                report.put("wakeHeld", wakeHeld(monitor, rival, runs))
                SystemClock.sleep(1500)
                report.put("idleDetection", detection(monitor, rival, monitor.current(), runs, 500))
                report.put("rivalFirst", rivalFirst(rival))
                SystemClock.sleep(1500)
                report.put("listenInProgress", listenInProgress(rival))
            }
        }
        val directory = File(context.filesDir, "mic-contention").apply { mkdirs() }
        File(directory, "report.json").writeText(report.toString(1))
        SpeechDevice.log("contention report=${File(directory, "report.json").absolutePath}")
        assertTrue("the rival never reported", (report.optJSONObject("idleDetection")?.optInt("reported", 0) ?: 0) > 0)
    }

    /**
     * Holds a background wake session (or, with `-e macawContentionResident true`, the resident one through its
     * in-process entry) for `-e macawContentionHold <seconds>` while a real app records, operated from outside (the
     * system recorder or an input method's voice key, roadmap P15.4.1): writes `files/mic-contention/hold.json` with the
     * plugin's sessions, the timeline of the active configurations (session ids, silenced ones) and the wake events.
     * zh-CN: 在外部操作真实应用录音 (系统录音机或输入法的语音键, 路线图 P15.4.1) 期间, 持有后台唤醒会话 (带 `-e macawContentionResident true`
     * 时经进程内入口持有常驻唤醒) `-e macawContentionHold <秒>`: 把插件的会话, 活动配置的时间线 (会话 id, 被静音的会话) 与唤醒事件写入
     * `files/mic-contention/hold.json`.
     */
    @Test
    fun hold() {
        val seconds = SpeechDevice.argument("macawContentionHold")?.toLongOrNull()
        assumeTrue("pass -e macawContentionHold <seconds>", seconds != null && seconds > 0)
        val resident = SpeechDevice.argument("macawContentionResident") == "true"
        val out = JSONObject().put("sdk", Build.VERSION.SDK_INT).put("model", Build.MODEL).put("resident", resident)
        ContentionMonitor(audio).use { monitor ->
            out.put("baselineSessions", JSONArray(monitor.current().sorted()))
            val wake = Wake(background = !resident, resident = resident)
            try {
                SystemClock.sleep(1500)
                val own = monitor.current()
                out.put("ownSessions", JSONArray(own.sorted()))
                SpeechDevice.log("contention hold ready own=${own.sorted()} seconds=$seconds")
                SystemClock.sleep(seconds!! * 1000)
                val timeline = JSONArray()
                monitor.polls.copy().forEach { snapshot ->
                    timeline.put("${snapshot.at - origin} sessions=${snapshot.sessions.sorted()} silenced=${snapshot.silenced.sorted()}")
                }
                out.put("timeline", timeline)
                out.put("ownSessionsAfter", JSONArray(monitor.current().sorted()))
            } finally {
                wake.close()
                out.put("wakeEvents", JSONArray(wake.since(0)))
            }
        }
        val directory = File(context.filesDir, "mic-contention").apply { mkdirs() }
        File(directory, "hold.json").writeText(out.toString(1))
        SpeechDevice.log("contention hold done")
    }

    /**
     * (a) and (b) while a background wake session records: the rival records [CONTENTION_RUNS] times for 2.5 s, then
     * [runs] detection cycles.
     * zh-CN: 后台唤醒会话录音期间的 (a) 与 (b): 对方录音 [CONTENTION_RUNS] 次, 每次 2.5 秒, 然后是 [runs] 次检测循环.
     */
    private fun wakeHeld(monitor: ContentionMonitor, rival: ContentionRival, runs: Int): JSONObject {
        val out = JSONObject()
        val wake = try {
            Wake(background = true)
        } catch (e: RuntimeException) {
            return out.put("thrown", e.message)
        }
        try {
            SystemClock.sleep(1500)
            val own = monitor.current()
            out.put("ownSessions", JSONArray(own.sorted()))
            val contention = JSONArray()
            repeat(CONTENTION_RUNS) { index ->
                val mark = wake.mark()
                val result = rival.record(100 + index, CONTENTION_MILLIS)
                SystemClock.sleep(2000)
                val json = rivalJson(result).put("wakeEvents", JSONArray(wake.since(mark)))
                if (result != null) {
                    val started = result.getLong(RivalRecorderActivity.KEY_STARTED_AT, 0)
                    val stopped = result.getLong(RivalRecorderActivity.KEY_STOPPED_AT, 0)
                    if (started > 0 && stopped > 0) {
                        json.put("ownSilencedDuring", monitor.anySilenced(own, started, stopped))
                        json.put("ownSilencedAfter", monitor.anySilenced(own, stopped + 1500, SystemClock.elapsedRealtime()))
                    }
                }
                contention.put(json)
            }
            out.put("contention", contention)
            out.put("detection", detection(monitor, rival, own, runs, 200))
            out.put("ownSessionsAfter", JSONArray(monitor.current().sorted()))
        } finally {
            wake.close()
            out.put("wakeEvents", JSONArray(wake.since(0)))
        }
        return out
    }

    /**
     * (b): [runs] cycles of a 1.5 s rival recording; the appearance and disappearance of the rival's session in the
     * callback and in the polled list against the rival's own start and stop times, and sessions that are neither the
     * plugin's ([own]) nor the rival's.
     * zh-CN: (b): [runs] 次 1.5 秒的对方录音; 对方会话在回调与轮询列表中出现与消失的时间, 相对对方自己的开始与停止时间, 以及既不是插件的 ([own]) 也不是
     * 对方的会话.
     */
    private fun detection(monitor: ContentionMonitor, rival: ContentionRival, own: Set<Int>, runs: Int, base: Int): JSONObject {
        val cycles = JSONArray()
        val latency: Map<String, MutableList<Long>> = listOf("callbackAppear", "callbackGone", "pollAppear", "pollGone").associateWith { ArrayList<Long>() }
        val misses = latency.keys.associateWith { 0 }.toMutableMap()
        var reported = 0
        var ownCollisions = 0
        var foreignCycles = 0
        repeat(runs) { index ->
            val result = rival.record(base + index, DETECTION_MILLIS)
            SystemClock.sleep(1500)
            val json = rivalJson(result)
            val session = result?.getInt(RivalRecorderActivity.KEY_SESSION, 0) ?: 0
            val started = result?.getLong(RivalRecorderActivity.KEY_STARTED_AT, 0) ?: 0
            val stopped = result?.getLong(RivalRecorderActivity.KEY_STOPPED_AT, 0) ?: 0
            if (result == null || session == 0 || started == 0L || stopped == 0L || result.containsKey(RivalRecorderActivity.KEY_FAILURE)) {
                cycles.put(json)
                return@repeat
            }
            reported++
            if (session in own) ownCollisions++
            val callback = monitor.callbacks.edges(session, started, stopped)
            val poll = monitor.polls.edges(session, started, stopped)
            listOf("callbackAppear" to callback.first, "callbackGone" to callback.second, "pollAppear" to poll.first, "pollGone" to poll.second).forEach { (key, value) ->
                if (value == null || value > MISS_MILLIS) misses[key] = misses.getValue(key) + 1
                if (value != null) latency.getValue(key) += value
                json.put(key, value ?: JSONObject.NULL)
            }
            val foreign = monitor.polls.sessionsBetween(started - 500, stopped + 500) - own - session
            if (foreign.isNotEmpty()) {
                foreignCycles++
                json.put("foreignSessions", JSONArray(foreign.sorted()))
            }
            cycles.put(json)
        }
        val out = JSONObject().put("runs", runs).put("reported", reported).put("ownCollisions", ownCollisions).put("foreignCycles", foreignCycles)
        latency.forEach { (key, values) ->
            out.put("${key}Misses", misses.getValue(key))
            if (values.isNotEmpty()) out.put("${key}MaxMs", values.max()).put("${key}MedianMs", values.sorted()[values.size / 2])
        }
        return out.put("callbackRegistered", monitor.registered).put("cycles", cycles)
    }

    /**
     * (a): a listen session and a background wake session opened while the rival records for 8 s.
     * zh-CN: (a): 对方录音 8 秒期间打开的听写会话与后台唤醒会话.
     */
    private fun rivalFirst(rival: ContentionRival): JSONObject {
        val out = JSONObject()
        rival.start(300, RIVAL_FIRST_MILLIS)
        SystemClock.sleep(1500)
        out.put("listen", listenFor(4000))
        out.put("listenRival", rivalJson(rival.await(300, RIVAL_FIRST_MILLIS + 15_000)))
        SystemClock.sleep(1500)
        rival.start(301, RIVAL_FIRST_MILLIS)
        SystemClock.sleep(1500)
        out.put("wake", try {
            Wake(background = true).let { wake ->
                SystemClock.sleep(4000)
                wake.close()
                JSONObject().put("events", JSONArray(wake.since(0)))
            }
        } catch (e: RuntimeException) {
            JSONObject().put("thrown", e.message)
        })
        out.put("wakeRival", rivalJson(rival.await(301, RIVAL_FIRST_MILLIS + 15_000)))
        return out
    }

    /**
     * (a): a running listen session while the rival records for 3 s.
     * zh-CN: (a): 对方录音 3 秒期间正在进行的听写会话.
     */
    private fun listenInProgress(rival: ContentionRival): JSONObject {
        val events = Listen()
        val session = try {
            SpeechDevice.plugin.openSession(listenOptions(), events)
        } catch (e: RuntimeException) {
            return JSONObject().put("thrown", e.message)
        }
        events.ready.await(60, TimeUnit.SECONDS)
        SystemClock.sleep(1500)
        val result = rival.record(400, CONTENTION_MILLIS + 500)
        SystemClock.sleep(2500)
        runCatching { session.cancel() }
        events.ended.await(15, TimeUnit.SECONDS)
        return JSONObject().put("events", JSONArray(events.list())).put("rival", rivalJson(result))
    }

    private fun listenFor(millis: Long): JSONObject {
        val events = Listen()
        val session = try {
            SpeechDevice.plugin.openSession(listenOptions(), events)
        } catch (e: RuntimeException) {
            return JSONObject().put("thrown", e.message)
        }
        SystemClock.sleep(millis)
        runCatching { session.cancel() }
        events.ended.await(15, TimeUnit.SECONDS)
        return JSONObject().put("events", JSONArray(events.list()))
    }

    private fun listenOptions() = SpeechDevice.request {
        putString(SpeechOptionKeys.MODEL, SpeechDevice.STREAMING)
        putLong(SpeechOptionKeys.TIMEOUT_MILLIS, 0)
    }

    private fun rivalJson(result: Bundle?): JSONObject = contentionRivalJson(result, origin)

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun stamp() = SystemClock.elapsedRealtime() - origin

    private fun describe(type: String, bundle: Bundle?): String {
        val code = bundle?.getString(SpeechContract.KEY_ERROR_CODE)
        val reason = bundle?.getString(SpeechResultKeys.REASON)
        val message = bundle?.getString(SpeechContract.KEY_ERROR_MESSAGE)?.take(120)
        return listOfNotNull("${stamp()} $type", code, reason, message?.let { "($it)" }).joinToString(" ")
    }

    /** A background wake session with its events. zh-CN: 后台唤醒会话及其事件. */
    private inner class Wake(background: Boolean, resident: Boolean = false) : AutoCloseable {
        private val events: MutableList<String> = Collections.synchronizedList(ArrayList())
        private val ready = CountDownLatch(1)
        private val ended = CountDownLatch(1)
        private val session: ISpeechSession

        init {
            val options = Bundle().apply {
                putInt(SpeechContract.KEY_CONTRACT_VERSION, SpeechContract.CALL_VERSION_3)
                putParcelableArrayList(SpeechOptionKeys.KEYWORDS, arrayListOf(Bundle().apply { putString(SpeechOptionKeys.KEYWORD, KEYWORD) }))
                putString(SpeechOptionKeys.MODEL, SpeechDevice.KWS)
                if (background) putBoolean(SpeechOptionKeys.BACKGROUND, true)
            }
            val callback = object : ISpeechWakeCallback.Stub() {
                override fun onReady(info: Bundle?) {
                    events += describe("ready", info)
                    ready.countDown()
                }

                override fun onWake(hit: Bundle?) {
                    events += describe("wake", hit)
                }

                override fun onWarning(warning: Bundle?) {
                    events += describe("warning", warning)
                }

                override fun onError(error: Bundle?) {
                    events += describe("error", error)
                }

                override fun onPaused(info: Bundle?) {
                    events += describe("paused", info)
                }

                override fun onResumed(info: Bundle?) {
                    events += describe("resumed", info)
                }

                override fun onEnd(end: Bundle?) {
                    events += describe("end", end)
                    ended.countDown()
                }
            }
            session = if (resident) {
                (SpeechDevice.plugin as SpeechPluginBinder).openResidentWakeSession(options, callback)
            } else {
                SpeechDevice.plugin.openWakeSession(options, callback, null)
            }
            ready.await(60, TimeUnit.SECONDS)
        }

        fun mark(): Int = events.size

        fun since(mark: Int): List<String> = synchronized(events) { events.drop(mark) }

        override fun close() {
            runCatching { session.cancel() }
            ended.await(15, TimeUnit.SECONDS)
        }
    }

    /** A listen session's events. zh-CN: 听写会话的事件. */
    private inner class Listen : ISpeechSessionCallback.Stub() {
        private val events: MutableList<String> = Collections.synchronizedList(ArrayList())
        val ready = CountDownLatch(1)
        val ended = CountDownLatch(1)

        fun list(): List<String> = synchronized(events) { events.toList() }

        override fun onReady(info: Bundle?) {
            events += describe("ready", info)
            ready.countDown()
        }

        override fun onPartial(result: Bundle?) = Unit
        override fun onFinal(result: Bundle?) = Unit
        override fun onEndpoint() = Unit
        override fun onVoiceActivity(activity: Bundle?) = Unit

        override fun onWarning(warning: Bundle?) {
            events += describe("warning", warning)
        }

        override fun onError(error: Bundle?) {
            events += describe("error", error)
        }

        override fun onEnd(end: Bundle?) {
            events += describe("end", end)
            ended.countDown()
        }
    }

    private companion object {
        const val KEYWORD = "小六小六"
        const val CONTENTION_RUNS = 5
        const val CONTENTION_MILLIS = 2_500L
        const val DETECTION_RUNS = 20
        const val DETECTION_MILLIS = 1_500L
        const val RIVAL_FIRST_MILLIS = 8_000L
        const val MISS_MILLIS = 1_000L
    }
}
