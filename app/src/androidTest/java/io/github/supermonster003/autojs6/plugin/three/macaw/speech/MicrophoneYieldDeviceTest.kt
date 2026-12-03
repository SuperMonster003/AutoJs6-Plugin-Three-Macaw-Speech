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
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.SpeechException
import org.autojs.plugin.speech.api.ISpeechSession
import org.autojs.plugin.speech.api.ISpeechSessionCallback
import org.autojs.plugin.speech.api.ISpeechWakeCallback
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.autojs.plugin.speech.api.SpeechOptionKeys
import org.autojs.plugin.speech.api.SpeechResultKeys
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Roadmap P15.4.2 - P15.4.4 on a device, with the test APK's [RivalRecorderActivity] as another app. Runs only with
 * `-e macawContention true`; the plugin must hold `RECORD_AUDIO` (granted by the maintainer), the wake word and streaming
 * models must be installed, and the test package gets `RECORD_AUDIO` through `pm grant`.
 *
 * - P15.4.2: a session of contract version 3 (a listen session, a foreground wake session, a background wake session
 *   without `autoYield`) hears `MICROPHONE_BUSY` when it opens while another app records and when another app starts
 *   while it runs; a listen session of version 1 keeps its old code.
 * - P15.4.3: `pause()` of a background wake session stops its recording (gone from the active recording configurations
 *   and from `dumpsys audio`), the other app records sound meanwhile and the wake word is not heard; after `resume()` it
 *   records again and hears the wake word; after the end both calls do nothing and fail nothing.
 * - P15.4.4: a background wake session with `autoYield` yields to the other app `macawYieldRuns` times (5 by default):
 *   `paused` and `resumed` with the reason `app`, never `MICROPHONE_BUSY`, the other app records sound each time, the
 *   session listens again within 5 s of the other app's end and hears the wake word. [RealRecorder] does the same with
 *   the voice input of a real input method (`-e macawRealAction <action> -e macawRealTap <x>,<y>`).
 *
 * Every test writes `files/mic-contention/yield-<name>.json` of the plugin and a `MacawDeviceRun` log line;
 * `.python/device_mic_contention.py yield` runs them and prints the results. On a phone the wake word plays through the
 * speaker (the script raises the music volume); `-e macawRoom virtual` plays it into the emulator's microphone.
 *
 * zh-CN: 设备上的路线图 P15.4.2 - P15.4.4, 以测试 APK 的 [RivalRecorderActivity] 作为另一个应用. 只在 `-e macawContention true` 时运行; 插件须已有
 * `RECORD_AUDIO` (由维护者授予), 须已安装唤醒词与流式模型, 测试包的 `RECORD_AUDIO` 经 `pm grant` 授予.
 *
 * - P15.4.2: 契约版本 3 的会话 (听写会话, 前台唤醒会话, 不带 `autoYield` 的后台唤醒会话) 在别的应用录音时打开, 以及运行中别的应用开始录音时, 都收到
 *   `MICROPHONE_BUSY`; 版本 1 的听写会话保持原来的 code.
 * - P15.4.3: 后台唤醒会话的 `pause()` 停止录音 (从活动录音配置与 `dumpsys audio` 中消失), 期间对方录到声音, 唤醒词不会命中; `resume()` 后重新录音并能
 *   命中唤醒词; 会话结束后两个调用都不做事也不报错.
 * - P15.4.4: 带 `autoYield` 的后台唤醒会话让出给对方 `macawYieldRuns` 次 (默认 5 次): 原因为 `app` 的 `paused` 与 `resumed`, 从不出现
 *   `MICROPHONE_BUSY`, 对方每次都录到声音, 对方结束后 5 秒内重新监听并能命中唤醒词. [RealRecorder] 用真实输入法的语音输入做同样的事
 *   (`-e macawRealAction <action> -e macawRealTap <x>,<y>`).
 *
 * 每个测试写入插件的 `files/mic-contention/yield-<name>.json` 与一行 `MacawDeviceRun` 日志; `.python/device_mic_contention.py yield` 运行它们并打印
 * 结果. 手机上唤醒词经扬声器播放 (脚本会调高媒体音量); `-e macawRoom virtual` 时播放到模拟器的麦克风.
 */
@RunWith(AndroidJUnit4::class)
class MicrophoneYieldDeviceTest {

    private val context get() = SpeechDevice.context
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val audio by lazy { context.getSystemService(AudioManager::class.java) }
    private val testPackage get() = instrumentation.context.packageName
    private val origin = SystemClock.elapsedRealtime()
    private val runs: Int get() = SpeechDevice.argument("macawYieldRuns")?.toIntOrNull()?.coerceIn(1, 20) ?: YIELD_RUNS

    @Before
    fun prerequisites() {
        assumeTrue("pass -e macawContention true", SpeechDevice.argument("macawContention") == "true")
        assumeTrue(
            "the plugin needs RECORD_AUDIO (granted by the maintainer)",
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
        assumeTrue("install the wake word and streaming models first", SpeechDevice.installed(SpeechDevice.KWS) && SpeechDevice.installed(SpeechDevice.STREAMING))
        shell("pm grant $testPackage ${Manifest.permission.RECORD_AUDIO}")
        AssistantDevice.setUpRoom()
    }

    @After
    fun cleanUp() {
        AssistantDevice.tearDownRoom()
    }

    /** P15.4.2, opened while the rival records. zh-CN: P15.4.2, 在对方录音时打开. */
    @Test
    fun microphoneBusyWhenOpenedWhileAnotherAppRecords() {
        val report = JSONObject()
        ContentionMonitor(audio).use { monitor ->
            ContentionRival(context, testPackage, ::shell).use { rival ->
                report.put("baselineForeign", JSONArray(monitor.foreign().toList()))
                Kind.entries.forEachIndexed { index, kind ->
                    val run = 500 + index
                    rival.start(run, RIVAL_OPEN_MILLIS)
                    await(3_000) { monitor.foreign().isNotEmpty() }
                    val channel = open(kind)
                    channel.events.started.await(15, TimeUnit.SECONDS)
                    await(OBSERVE_MILLIS) { channel.events.busy(0) || channel.events.ended }
                    channel.close()
                    val result = rival.await(run, RIVAL_OPEN_MILLIS + 15_000)
                    report.put(kind.key, json(channel, 0).put("rival", rivalJson(result)))
                    SystemClock.sleep(GAP_MILLIS)
                }
            }
        }
        write("busy-start", report)
        assertBusy(report)
    }

    /** P15.4.2, running when the rival starts. zh-CN: P15.4.2, 运行中对方开始录音. */
    @Test
    fun microphoneBusyWhenAnotherAppStartsRecording() {
        val report = JSONObject()
        ContentionMonitor(audio).use { monitor ->
            ContentionRival(context, testPackage, ::shell).use { rival ->
                report.put("baselineForeign", JSONArray(monitor.foreign().toList()))
                Kind.entries.forEachIndexed { index, kind ->
                    val channel = open(kind)
                    channel.events.started.await(15, TimeUnit.SECONDS)
                    SystemClock.sleep(1_000)
                    val mark = channel.events.mark()
                    val run = 600 + index
                    rival.start(run, RIVAL_PROGRESS_MILLIS)
                    await(OBSERVE_MILLIS) { channel.events.busy(mark) }
                    val result = rival.await(run, RIVAL_PROGRESS_MILLIS + 15_000)
                    channel.close()
                    report.put(kind.key, json(channel, mark).put("rival", rivalJson(result)))
                    SystemClock.sleep(GAP_MILLIS)
                }
            }
        }
        write("busy-progress", report)
        assertBusy(report)
    }

    /** P15.4.3: `pause()` / `resume()` of a background wake session. zh-CN: P15.4.3: 后台唤醒会话的 `pause()` / `resume()`. */
    @Test
    fun aScriptPauseFreesTheMicrophone() {
        val report = JSONObject()
        val uid = context.applicationInfo.uid
        ContentionMonitor(audio).use { monitor ->
            ContentionRival(context, testPackage, ::shell).use { rival ->
                Wake(background = true, autoYield = false).use { wake ->
                    assertTrue("the wake session is ready: ${wake.events.all().map(::describe)}", wake.ready)
                    report.put("ownBefore", await(5_000) { monitor.own().isNotEmpty() })
                    report.put("dumpsysBefore", DumpsysRecordings.of(::shell, uid).json())
                    val mark = wake.events.mark()
                    val pausedAt = SystemClock.elapsedRealtime()
                    report.put("pauseAnswered", wake.pause() != null)
                    report.put("pausedEvent", await(3_000) { wake.events.first("paused", SpeechContract.PAUSE_REASON_SCRIPT, mark) != null })
                    report.put("ownGone", await(3_000) { monitor.own().isEmpty() })
                    report.put("ownGoneMillis", SystemClock.elapsedRealtime() - pausedAt)
                    report.put("dumpsysPaused", DumpsysRecordings.of(::shell, uid).json())
                    val result = rival.record(800, RIVAL_PAUSE_MILLIS)
                    report.put("rival", rivalJson(result)).put("rivalHeard", rivalHeard(result))
                    report.put("pausedHits", heardOnce(wake))
                    val resumeMark = wake.events.mark()
                    wake.resume()
                    report.put("resumedEvent", await(3_000) { wake.events.first("resumed", SpeechContract.PAUSE_REASON_SCRIPT, resumeMark) != null })
                    report.put("ownBack", await(3_000) { monitor.own().isNotEmpty() })
                    report.put("plays", heard(wake))
                    report.put("busyWhilePaused", wake.events.busy(mark, resumeMark))
                    wake.close()
                    report.put("callsAfterEnd", runCatching { wake.pause(); wake.resume() }.isSuccess)
                    report.put("events", JSONArray(wake.events.all().map(::describe)))
                }
            }
        }
        write("script-pause", report)
        assertTrue("paused with the reason script: $report", report.getBoolean("pausedEvent"))
        assertTrue("the plugin recorded before the pause", report.getBoolean("ownBefore"))
        assertTrue("the plugin's recording is gone while paused", report.getBoolean("ownGone"))
        val before = report.getJSONObject("dumpsysBefore")
        if (before.getInt("active") > 0) assertTrue("dumpsys audio lists no recording of the plugin while paused", report.getJSONObject("dumpsysPaused").getInt("active") == 0)
        assertTrue("the rival records sound while paused", report.getBoolean("rivalHeard"))
        assertTrue("the wake word is not heard while paused", report.getInt("pausedHits") == 0)
        assertFalse("no MICROPHONE_BUSY while paused", report.getBoolean("busyWhilePaused"))
        assertTrue("resumed with the reason script", report.getBoolean("resumedEvent"))
        assertTrue("records again after resume()", report.getBoolean("ownBack"))
        assertTrue("hears the wake word after resume()", report.getInt("plays") > 0)
        assertTrue("pause() and resume() after the end fail nothing", report.getBoolean("callsAfterEnd"))
    }

    /** P15.4.4 with the rival. zh-CN: P15.4.4, 对方为测试录音应用. */
    @Test
    fun aBackgroundWakeYieldsToAnotherApp() {
        val report = JSONObject()
        val cycles = JSONArray()
        ContentionMonitor(audio).use { monitor ->
            ContentionRival(context, testPackage, ::shell).use { rival ->
                report.put("baselineForeign", JSONArray(monitor.foreign().toList()))
                Wake(background = true, autoYield = true).use { wake ->
                    assertTrue("the wake session is ready: ${wake.events.all().map(::describe)}", wake.ready)
                    SystemClock.sleep(1_000)
                    repeat(runs) { index ->
                        val mark = wake.events.mark()
                        val run = 700 + index
                        rival.start(run, RIVAL_YIELD_MILLIS)
                        val yielded = await(5_000) { wake.events.first("paused", SpeechContract.PAUSE_REASON_APP, mark) != null }
                        val ownGone = await(5_000) { monitor.own().isEmpty() }
                        val result = rival.await(run, RIVAL_YIELD_MILLIS + 15_000)
                        val stoppedAt = result?.getLong(RivalRecorderActivity.KEY_STOPPED_AT, 0L)?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
                        cycles.put(afterYield(wake, mark, yielded, ownGone, stoppedAt).put("heard", rivalHeard(result)).put("rival", rivalJson(result)))
                    }
                    report.put("busy", wake.events.busy(0))
                    report.put("events", JSONArray(wake.events.all().map(::describe)))
                }
            }
        }
        report.put("cycles", cycles)
        write("yield-rival", report)
        assertYield(report)
    }

    /** P15.4.4 with a real input method. zh-CN: P15.4.4, 对方为真实输入法. */
    @Test
    fun aBackgroundWakeYieldsToARealApp() {
        val real = RealRecorder.fromArguments(::shell)
        assumeTrue("pass -e macawRealAction <action> -e macawRealTap <x>,<y>", real != null)
        real!!
        val report = JSONObject()
        val cycles = JSONArray()
        ContentionMonitor(audio).use { monitor ->
            report.put("baselineForeign", JSONArray(monitor.foreign().toList()))
            report.put("warmUp", real.warmUp(monitor).json(origin))
            Wake(background = true, autoYield = true).use { wake ->
                assertTrue("the wake session is ready: ${wake.events.all().map(::describe)}", wake.ready)
                try {
                    for (index in 0 until runs) {
                        val mark = wake.events.mark()
                        // `ready` comes before the recording shows in the active configurations.
                        await(5_000) { monitor.own().isNotEmpty() }
                        val ownBefore = monitor.own()
                        val cycle = real.cycle(monitor, REAL_RECORD_MILLIS)
                        val goneAt = cycle.goneAt
                        if (cycle.failure != null || goneAt == null) {
                            cycles.put(JSONObject().put("real", cycle.json(origin)))
                            break
                        }
                        val paused = wake.events.first("paused", SpeechContract.PAUSE_REASON_APP, mark)
                        val yielded = paused != null && paused.at <= cycle.appearedAt + YIELD_GRACE_MILLIS
                        val ownDuring = monitor.polls.between(cycle.appearedAt + YIELD_GRACE_MILLIS, goneAt).any { snapshot -> snapshot.sessions.any { it in ownBefore } }
                        cycles.put(afterYield(wake, mark, yielded, ownBefore.isNotEmpty() && !ownDuring, goneAt).put("heard", !cycle.silenced).put("real", cycle.json(origin)))
                    }
                } finally {
                    real.leave()
                }
                report.put("busy", wake.events.busy(0))
                report.put("events", JSONArray(wake.events.all().map(::describe)))
            }
        }
        report.put("cycles", cycles)
        write("yield-real", report)
        assertYield(report)
    }

    // Helpers ---------------------------------------------------------------------------------------------------------

    /** After the other app's end at [stoppedAt]: when the session resumed, and whether it hears the wake word. zh-CN: 对方结束后: 何时恢复, 能否命中唤醒词. */
    private fun afterYield(wake: Wake, mark: Int, yielded: Boolean, ownGone: Boolean, stoppedAt: Long): JSONObject {
        await(RESUME_LIMIT_MILLIS + 5_000) { wake.events.first("resumed", SpeechContract.PAUSE_REASON_APP, mark) != null }
        val resumed = wake.events.first("resumed", SpeechContract.PAUSE_REASON_APP, mark)
        return JSONObject()
            .put("yielded", yielded)
            .put("ownGone", ownGone)
            .put("resumeMillis", resumed?.let { it.at - stoppedAt } ?: JSONObject.NULL)
            .put("plays", heard(wake))
    }

    private fun assertYield(report: JSONObject) {
        val cycles = report.getJSONArray("cycles")
        assertTrue("$runs cycles ran: $cycles", cycles.length() == runs)
        for (index in 0 until cycles.length()) {
            val cycle = cycles.getJSONObject(index)
            val failure = cycle.optJSONObject("real")?.opt("failure")
            assertTrue("cycle $index: the real app recorded: $cycle", failure == null || failure == JSONObject.NULL)
            assertTrue("cycle $index: paused with the reason app: $cycle", cycle.getBoolean("yielded"))
            assertTrue("cycle $index: the plugin's recording is gone meanwhile: $cycle", cycle.getBoolean("ownGone"))
            assertTrue("cycle $index: the other app records sound: $cycle", cycle.getBoolean("heard"))
            val resume = cycle.opt("resumeMillis")
            assertTrue("cycle $index: listens again within 5 s: $cycle", resume is Number && resume.toLong() <= RESUME_LIMIT_MILLIS)
            assertTrue("cycle $index: hears the wake word after resuming: $cycle", cycle.getInt("plays") > 0)
        }
        assertFalse("a session that yields never hears MICROPHONE_BUSY", report.getBoolean("busy"))
    }

    private fun assertBusy(report: JSONObject) {
        Kind.entries.forEach { kind ->
            val entry = report.getJSONObject(kind.key)
            if (kind.version3) {
                assertTrue("${kind.key} hears MICROPHONE_BUSY: $entry", entry.getBoolean("busy"))
            } else {
                assertFalse("${kind.key} keeps its old code: $entry", entry.getBoolean("busy"))
            }
        }
    }

    /** Plays the wake word until the session hears it, at most [MAX_PLAYS] times; answers the plays, 0 when never heard. zh-CN: 播放直到命中; 返回播放次数. */
    private fun heard(wake: Wake): Int {
        val before = wake.hits.get()
        for (play in 1..MAX_PLAYS) {
            AssistantDevice.play(KEYWORD_AUDIO)
            if (await(HIT_WAIT_MILLIS) { wake.hits.get() > before }) return play
        }
        return 0
    }

    /** Plays the wake word once; answers the hits. zh-CN: 播放一次; 返回命中数. */
    private fun heardOnce(wake: Wake): Int {
        val before = wake.hits.get()
        AssistantDevice.play(KEYWORD_AUDIO)
        await(HIT_WAIT_MILLIS) { wake.hits.get() > before }
        return wake.hits.get() - before
    }

    private fun json(channel: Channel, from: Int): JSONObject {
        val busy = channel.events.slice(from).firstOrNull { it.code == SpeechErrorCodes.MICROPHONE_BUSY }
        return JSONObject()
            .put("busy", busy != null)
            .put("busyType", busy?.type ?: JSONObject.NULL)
            .put("codes", JSONArray(channel.events.slice(from).mapNotNull { it.code }.distinct()))
            .put("events", JSONArray(channel.events.all().map(::describe)))
    }

    private fun open(kind: Kind): Channel = when (kind) {
        Kind.LISTEN_3 -> Listen(SpeechContract.CALL_VERSION_3)
        Kind.LISTEN_1 -> Listen(SpeechContract.CALL_VERSION_1)
        Kind.WAKE_3 -> Wake(background = false, autoYield = null)
        Kind.BACKGROUND_3 -> Wake(background = true, autoYield = false)
    }

    private fun write(name: String, report: JSONObject) {
        report.put("sdk", Build.VERSION.SDK_INT).put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL)
        val file = File(context.filesDir, "mic-contention/yield-$name.json")
        file.parentFile?.mkdirs()
        file.writeText(report.toString(1))
        SpeechDevice.log("mic yield $name ${report.toString().take(3_000)}")
    }

    private fun await(millis: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + millis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return true
            SystemClock.sleep(POLL_MILLIS)
        }
        return condition()
    }

    private fun rivalJson(result: Bundle?): JSONObject = contentionRivalJson(result, origin)

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun describe(event: Event): String =
        listOfNotNull("${event.at - origin} ${event.type}", event.code, event.reason, event.message?.let { "($it)" }).joinToString(" ")

    /** The sessions of P15.4.2. zh-CN: P15.4.2 的会话. */
    private enum class Kind(val key: String, val version3: Boolean) {
        LISTEN_3("listenV3", true),
        LISTEN_1("listenV1", false),
        WAKE_3("foregroundWakeV3", true),
        BACKGROUND_3("backgroundWakeV3", true),
    }

    private data class Event(val at: Long, val type: String, val code: String?, val reason: String?, val message: String?)

    /** The events of a session; [started] counts down at `ready`, `error` or `end`. zh-CN: 会话的事件; [started] 在 `ready`, `error` 或 `end` 时倒数. */
    private class Events {
        private val list: MutableList<Event> = Collections.synchronizedList(ArrayList())
        val started = CountDownLatch(1)
        val endLatch = CountDownLatch(1)
        val ended: Boolean get() = endLatch.count == 0L

        fun add(type: String, bundle: Bundle?) {
            list += Event(
                SystemClock.elapsedRealtime(),
                type,
                bundle?.getString(SpeechContract.KEY_ERROR_CODE),
                bundle?.getString(SpeechResultKeys.REASON),
                bundle?.getString(SpeechContract.KEY_ERROR_MESSAGE)?.take(160),
            )
            if (type == "ready" || type == "error" || type == "end") started.countDown()
            if (type == "end") endLatch.countDown()
        }

        fun thrown(e: Exception) {
            list += Event(SystemClock.elapsedRealtime(), "thrown", (e as? SpeechException)?.code, null, e.message?.take(160))
            started.countDown()
            endLatch.countDown()
        }

        fun mark(): Int = list.size

        fun all(): List<Event> = synchronized(list) { list.toList() }

        fun slice(from: Int, to: Int = Int.MAX_VALUE): List<Event> = synchronized(list) { list.subList(from.coerceAtMost(list.size), to.coerceAtMost(list.size)).toList() }

        fun busy(from: Int, to: Int = Int.MAX_VALUE): Boolean = slice(from, to).any { it.code == SpeechErrorCodes.MICROPHONE_BUSY }

        fun first(type: String, reason: String, from: Int): Event? = slice(from).firstOrNull { it.type == type && it.reason == reason }
    }

    private interface Channel : AutoCloseable {
        val events: Events
    }

    /** A listen session of contract version [version]. zh-CN: 契约版本 [version] 的听写会话. */
    private class Listen(version: Int) : Channel {
        override val events = Events()
        private val session: ISpeechSession?

        init {
            val options = Bundle().apply {
                putInt(SpeechContract.KEY_CONTRACT_VERSION, version)
                putString(SpeechOptionKeys.MODEL, SpeechDevice.STREAMING)
                putLong(SpeechOptionKeys.TIMEOUT_MILLIS, 0)
            }
            session = try {
                SpeechDevice.plugin.openSession(options, object : ISpeechSessionCallback.Stub() {
                    override fun onReady(info: Bundle?) = events.add("ready", info)
                    override fun onPartial(result: Bundle?) = Unit
                    override fun onFinal(result: Bundle?) = Unit
                    override fun onEndpoint() = Unit
                    override fun onVoiceActivity(activity: Bundle?) = Unit
                    override fun onWarning(warning: Bundle?) = events.add("warning", warning)
                    override fun onError(error: Bundle?) = events.add("error", error)
                    override fun onEnd(end: Bundle?) = events.add("end", end)
                })
            } catch (e: Exception) {
                events.thrown(e)
                null
            }
        }

        override fun close() {
            runCatching { session?.cancel() }
            events.endLatch.await(15, TimeUnit.SECONDS)
        }
    }

    /**
     * A wake session of contract version 3 for [KEYWORD]; [autoYield] null leaves the option out.
     * zh-CN: 契约版本 3, 唤醒词为 [KEYWORD] 的唤醒会话; [autoYield] 为 null 时不传该选项.
     */
    private class Wake(background: Boolean, autoYield: Boolean?) : Channel {
        override val events = Events()
        val hits = AtomicInteger()
        private val session: ISpeechSession?
        val ready: Boolean

        init {
            val options = Bundle().apply {
                putInt(SpeechContract.KEY_CONTRACT_VERSION, SpeechContract.CALL_VERSION_3)
                putParcelableArrayList(SpeechOptionKeys.KEYWORDS, arrayListOf(Bundle().apply { putString(SpeechOptionKeys.KEYWORD, KEYWORD) }))
                putString(SpeechOptionKeys.MODEL, SpeechDevice.KWS)
                if (background) putBoolean(SpeechOptionKeys.BACKGROUND, true)
                if (autoYield != null) putBoolean(SpeechOptionKeys.AUTO_YIELD, autoYield)
            }
            val callback = object : ISpeechWakeCallback.Stub() {
                override fun onReady(info: Bundle?) = events.add("ready", info)

                override fun onWake(hit: Bundle?) {
                    hits.incrementAndGet()
                    events.add("wake", hit)
                }

                override fun onWarning(warning: Bundle?) = events.add("warning", warning)
                override fun onError(error: Bundle?) = events.add("error", error)
                override fun onPaused(info: Bundle?) = events.add("paused", info)
                override fun onResumed(info: Bundle?) = events.add("resumed", info)
                override fun onEnd(end: Bundle?) = events.add("end", end)
            }
            session = try {
                SpeechDevice.plugin.openWakeSession(options, callback, null)
            } catch (e: Exception) {
                events.thrown(e)
                null
            }
            events.started.await(60, TimeUnit.SECONDS)
            ready = events.all().any { it.type == "ready" }
        }

        fun pause(): Bundle? = session?.pause(Bundle())

        fun resume(): Bundle? = session?.resume(Bundle())

        override fun close() {
            runCatching { session?.cancel() }
            events.endLatch.await(15, TimeUnit.SECONDS)
        }
    }

    private companion object {
        /** The keyword of `kws-zh-6.wav` (ResidentWakeDeviceTest). zh-CN: `kws-zh-6.wav` 中的关键词. */
        const val KEYWORD = "朱丽楠"
        const val KEYWORD_AUDIO = "test-audio/kws-zh-6.wav"
        const val HIT_WAIT_MILLIS = 3_000L
        const val MAX_PLAYS = 3
        const val YIELD_RUNS = 5
        const val RIVAL_OPEN_MILLIS = 10_000L
        const val RIVAL_PROGRESS_MILLIS = 4_000L
        const val RIVAL_PAUSE_MILLIS = 2_500L
        const val RIVAL_YIELD_MILLIS = 3_000L
        const val REAL_RECORD_MILLIS = 6_000L
        const val OBSERVE_MILLIS = 4_000L

        /** P15.4.4: the session listens again within 5 s of the other app's end. zh-CN: P15.4.4: 对方结束后 5 秒内重新监听. */
        const val RESUME_LIMIT_MILLIS = 5_000L

        /** The pause follows the other app's start within this time. zh-CN: 对方开始后在这段时间内暂停. */
        const val YIELD_GRACE_MILLIS = 1_500L
        const val GAP_MILLIS = 1_500L
        const val POLL_MILLIS = 20L
    }
}
