package io.github.supermonster003.autojs6.plugin.three.macaw.speech

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import androidx.core.content.ContextCompat
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.OwnRecordings
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/*
 * The tools of the microphone contention tests (roadmap P15.4): the test APK's RivalRecorderActivity as another app, and
 * a monitor of the active recording configurations. Shared by MicrophoneContentionProbeTest (P15.4.1),
 * MicrophoneYieldDeviceTest and ResidentWakeDeviceTest (P15.4.2 - P15.4.4).
 * zh-CN: 麦克风占用测试的工具 (路线图 P15.4): 作为另一个应用的测试 APK RivalRecorderActivity, 以及活动录音配置的监视器. 由
 * MicrophoneContentionProbeTest (P15.4.1), MicrophoneYieldDeviceTest 与 ResidentWakeDeviceTest (P15.4.2 - P15.4.4) 共用.
 */

private const val MONITOR_POLL_MILLIS = 20L

/**
 * The rival heard sound: it recorded, Android never silenced it and at least half of its samples are not zero (P15.4.1
 * measured 91 - 97 % when heard and 0 % when silenced).
 * zh-CN: 对方录到了声音: 已录音, Android 从未将其静音, 且至少一半样本不为零 (P15.4.1 测得录到时 91 - 97 %, 被静音时 0 %).
 */
internal fun rivalHeard(result: Bundle?): Boolean {
    if (result == null || result.containsKey(RivalRecorderActivity.KEY_FAILURE)) return false
    val samples = result.getLong(RivalRecorderActivity.KEY_SAMPLES, 0)
    val nonZero = result.getLong(RivalRecorderActivity.KEY_NON_ZERO, 0)
    return samples > 0 && nonZero * 2 >= samples && result.getInt(RivalRecorderActivity.KEY_SILENCED_SEEN, 0) == 0
}

internal fun contentionRivalJson(result: Bundle?, origin: Long): JSONObject {
    val json = JSONObject()
    if (result == null) return json.put("missing", true)
    result.getString(RivalRecorderActivity.KEY_FAILURE)?.let { json.put("failure", it) }
    val samples = result.getLong(RivalRecorderActivity.KEY_SAMPLES, 0)
    val nonZero = result.getLong(RivalRecorderActivity.KEY_NON_ZERO, 0)
    json.put("session", result.getInt(RivalRecorderActivity.KEY_SESSION, 0))
        .put("samples", samples)
        .put("nonZeroPercent", if (samples > 0) nonZero * 100 / samples else 0)
        .put("peak", result.getInt(RivalRecorderActivity.KEY_PEAK, 0))
        .put("silencedChecks", result.getInt(RivalRecorderActivity.KEY_SILENCED_CHECKS, 0))
        .put("silencedSeen", result.getInt(RivalRecorderActivity.KEY_SILENCED_SEEN, 0))
        .put("readErrors", result.getInt(RivalRecorderActivity.KEY_READ_ERRORS, 0))
    val started = result.getLong(RivalRecorderActivity.KEY_STARTED_AT, 0)
    if (started > 0) json.put("startedAt", started - origin)
    return json
}

/**
 * The rival: started through `am start`, its result arrives by broadcast.
 * zh-CN: 对方: 经 `am start` 启动, 结果以广播送达.
 */
internal class ContentionRival(private val context: Context, private val testPackage: String, private val shell: (String) -> String) : AutoCloseable {
    private val results = LinkedBlockingQueue<Bundle>()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            results += intent.extras ?: Bundle()
        }
    }

    init {
        val filter = IntentFilter(RivalRecorderActivity.ACTION_RESULT)
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    fun start(run: Int, millis: Long) {
        shell("am start -W -n $testPackage/${RivalRecorderActivity::class.java.name} --ei ${RivalRecorderActivity.EXTRA_RUN} $run --el ${RivalRecorderActivity.EXTRA_MILLIS} $millis")
    }

    fun await(run: Int, timeoutMillis: Long): Bundle? {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (true) {
            val left = deadline - SystemClock.elapsedRealtime()
            if (left <= 0) return null
            val next = results.poll(left, TimeUnit.MILLISECONDS) ?: return null
            if (next.getInt(RivalRecorderActivity.EXTRA_RUN, -1) == run) return next
        }
    }

    fun record(run: Int, millis: Long): Bundle? {
        start(run, millis)
        return await(run, millis + 15_000)
    }

    override fun close() {
        context.unregisterReceiver(receiver)
    }
}

/** A recording configuration list at a time: session ids and, on API 29+, which are silenced. zh-CN: 某一时刻的录音配置: 会话 id, API 29+ 上还有哪些被静音. */
internal data class RecordingSnapshot(val at: Long, val sessions: Set<Int>, val silenced: Set<Int>)

internal class RecordingSnapshots {
    private val list: MutableList<RecordingSnapshot> = Collections.synchronizedList(ArrayList())

    fun add(snapshot: RecordingSnapshot) = synchronized(list) {
        val last = list.lastOrNull()
        if (last == null || last.sessions != snapshot.sessions || last.silenced != snapshot.silenced) list += snapshot
    }

    fun copy(): List<RecordingSnapshot> = synchronized(list) { list.toList() }

    /** Appearance and disappearance latency of [session] against [started] / [stopped]. zh-CN: [session] 的出现与消失延迟. */
    fun edges(session: Int, started: Long, stopped: Long): Pair<Long?, Long?> {
        val all = copy()
        val appear = all.firstOrNull { it.at >= started - 3000 && session in it.sessions } ?: return null to null
        val gone = all.firstOrNull { it.at > appear.at && session !in it.sessions }
        return (appear.at - started) to gone?.let { it.at - stopped }
    }

    fun between(from: Long, to: Long): List<RecordingSnapshot> = copy().let { all -> listOfNotNull(all.lastOrNull { it.at <= from }) + all.filter { it.at in (from + 1)..to } }

    fun sessionsBetween(from: Long, to: Long): Set<Int> = between(from, to).flatMap { it.sessions }.toSet()
}

/**
 * The recording callback on a thread of its own and a 20 ms poll of the active configurations.
 * zh-CN: 在独立线程上的录音回调, 以及每 20 ms 一次的活动配置轮询.
 */
internal class ContentionMonitor(private val audio: AudioManager) : AutoCloseable {
    val callbacks = RecordingSnapshots()
    val polls = RecordingSnapshots()
    private val handlerThread = HandlerThread("MacawContentionCallback").apply { start() }
    private val callback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            callbacks.add(snapshot(configs))
        }
    }
    val registered: Boolean = runCatching { audio.registerAudioRecordingCallback(callback, Handler(handlerThread.looper)) }.isSuccess

    @Volatile
    private var polling = true
    private val poller = thread(name = "MacawContentionPoll") {
        while (polling) {
            polls.add(snapshot(audio.activeRecordingConfigurations))
            SystemClock.sleep(MONITOR_POLL_MILLIS)
        }
    }

    fun current(): Set<Int> = audio.activeRecordingConfigurations.map { it.clientAudioSessionId }.toSet()

    /** The plugin's own active recordings ([OwnRecordings]). zh-CN: 插件自己正在进行的录音 ([OwnRecordings]). */
    fun own(): Set<Int> = current().filterTo(HashSet()) { OwnRecordings.contains(it) }

    /** The active recordings of other apps. zh-CN: 其他应用正在进行的录音. */
    fun foreign(): Set<Int> = current().filterNotTo(HashSet()) { OwnRecordings.contains(it) }

    fun anySilenced(sessions: Set<Int>, from: Long, to: Long): Boolean = polls.between(from, to).any { snapshot -> snapshot.silenced.any { it in sessions } }

    private fun snapshot(configs: List<AudioRecordingConfiguration>): RecordingSnapshot = RecordingSnapshot(
        SystemClock.elapsedRealtime(),
        configs.map { it.clientAudioSessionId }.toSet(),
        if (Build.VERSION.SDK_INT >= 29) configs.filter { it.isClientSilenced }.map { it.clientAudioSessionId }.toSet() else emptySet(),
    )

    override fun close() {
        polling = false
        poller.join(1000)
        runCatching { audio.unregisterAudioRecordingCallback(callback) }
        handlerThread.quitSafely()
    }
}

/**
 * The recordings of a uid in `dumpsys audio` (the RecordActivityMonitor states, before its event log): [active] counts
 * the active ones, [lines] keeps every line of the uid as evidence; [found] is false when the section is missing.
 * zh-CN: `dumpsys audio` 中某 uid 的录音 (RecordActivityMonitor 的状态部分, 位于其事件日志之前): [active] 是进行中的数目, [lines] 保留该 uid
 * 的每一行作为证据; 找不到该部分时 [found] 为 false.
 */
internal data class DumpsysRecordings(val found: Boolean, val active: Int, val lines: List<String>) {
    fun json(): JSONObject = JSONObject().put("found", found).put("active", active).put("lines", org.json.JSONArray(lines.map { it.trim().take(240) }))

    companion object {
        private val RIID = Regex("""riid \d+; active (true|false)""")
        private val EVENT = Regex("""\brec (start|stop|update|release|unregister)\b""")

        fun of(shell: (String) -> String, uid: Int): DumpsysRecordings {
            val lines = shell("dumpsys audio").lines()
            val start = lines.indexOfFirst { "RecordActivityMonitor" in it }
            if (start < 0) return DumpsysRecordings(false, 0, emptyList())
            val ownUid = Regex("""\buid:$uid\b""")
            var active = false
            var count = 0
            val mine = ArrayList<String>()
            for (line in lines.drop(start + 1)) {
                if (EVENT.containsMatchIn(line)) break
                RIID.find(line)?.let { active = it.groupValues[1] == "true" }
                if (ownUid.containsMatchIn(line)) {
                    mine += line
                    if (active) count++
                }
            }
            return DumpsysRecordings(true, count, mine)
        }
    }
}

/**
 * A real app that records (roadmap P15.4.4): `-e macawRealAction <action>` opens a screen with a text field (for example
 * `com.android.settings.action.SETTINGS_SEARCH`), `-e macawRealTap <x>,<y>` is the voice key of the input method on
 * that screen and `-e macawRealStop <x>,<y>` the key that ends the voice input (the voice key itself when missing; Sogou
 * replaces the keyboard with a voice panel whose stop key sits elsewhere). The test taps only these keys, and the voice
 * key only while the input method is shown; it never taps anything else. Every cycle opens the screen afresh and leaves
 * it, so the input method starts from its keyboard each time. Null without the first two arguments.
 * zh-CN: 一个真实的录音应用 (路线图 P15.4.4): `-e macawRealAction <action>` 打开带输入框的页面 (例如
 * `com.android.settings.action.SETTINGS_SEARCH`), `-e macawRealTap <x>,<y>` 是该页面上输入法的语音键, `-e macawRealStop <x>,<y>`
 * 是结束语音输入的键 (不给时就是语音键本身; 搜狗会把键盘换成语音面板, 停止键在别处). 测试只点按这些键, 且语音键只在输入法显示时点按;
 * 从不点按其他任何东西. 每轮都重新打开页面并在结束后离开, 让输入法每次都从键盘开始. 没有前两个参数时为 null.
 */
internal class RealRecorder private constructor(
    private val shell: (String) -> String,
    private val action: String,
    private val x: Int,
    private val y: Int,
    private val stopX: Int,
    private val stopY: Int,
) {

    /**
     * One voice input: the foreign [sessions], when they appeared and were all gone, whether Android silenced any, and why
     * the cycle failed. zh-CN: 一次语音输入: 其他应用的 [sessions], 出现与全部消失的时刻, 是否有被 Android 静音的, 以及失败原因.
     */
    data class Cycle(val sessions: Set<Int>, val appearedAt: Long, val goneAt: Long?, val silenced: Boolean, val failure: String?) {
        fun json(origin: Long): JSONObject = JSONObject()
            .put("sessions", org.json.JSONArray(sessions.toList()))
            .put("appearedAt", if (appearedAt > 0) appearedAt - origin else JSONObject.NULL)
            .put("recordedMillis", goneAt?.let { it - appearedAt } ?: JSONObject.NULL)
            .put("silenced", silenced)
            .put("failure", failure ?: JSONObject.NULL)
    }

    private fun open() {
        shell("am start -W -a $action")
        SystemClock.sleep(OPEN_SETTLE_MILLIS)
    }

    fun leave() {
        shell("input keyevent KEYCODE_HOME")
    }

    /**
     * One uncounted voice input before the counted ones, while the plugin does not record: on the Mi Pad the first voice
     * input of Sogou after an install twice did not start within [APPEAR_MILLIS] and the later ones did. A failure here
     * says nothing about the plugin. zh-CN: 计数之前做一次不计数的语音输入, 此时插件不在录音: 小米平板上装包后搜狗的第一次语音输入两次没有在
     * [APPEAR_MILLIS] 内开始, 之后的都正常. 这一次失败与插件无关.
     */
    fun warmUp(monitor: ContentionMonitor): Cycle = cycle(monitor, WARM_UP_MILLIS)

    /**
     * Opens the screen, taps the voice key, waits for another app's recording, lets it record [recordMillis], taps the
     * stop key while it still records, waits until every foreign recording ended and leaves the screen.
     * zh-CN: 打开页面, 点按语音键, 等待其他应用开始录音, 让它录 [recordMillis], 仍在录音时点按停止键, 等待其他应用的录音全部结束, 然后离开页面.
     */
    fun cycle(monitor: ContentionMonitor, recordMillis: Long): Cycle {
        open()
        try {
            return record(monitor, recordMillis)
        } finally {
            leave()
        }
    }

    private fun record(monitor: ContentionMonitor, recordMillis: Long): Cycle {
        if (!IME_SHOWN.containsMatchIn(shell("dumpsys input_method"))) return Cycle(emptySet(), 0, null, false, "the input method is not shown")
        val tapped = SystemClock.elapsedRealtime()
        shell("input tap $x $y")
        val sessions = HashSet<Int>()
        while (SystemClock.elapsedRealtime() - tapped < APPEAR_MILLIS && sessions.isEmpty()) {
            sessions += monitor.foreign()
            if (sessions.isEmpty()) SystemClock.sleep(MONITOR_POLL_MILLIS)
        }
        if (sessions.isEmpty()) return Cycle(emptySet(), 0, null, false, "no recording within ${APPEAR_MILLIS / 1000} s of the tap")
        val appearedAt = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - appearedAt < recordMillis) {
            val now = monitor.foreign()
            if (now.isEmpty()) break
            sessions += now
            SystemClock.sleep(50)
        }
        // The input method may stop by itself on silence: a second tap would start it again.
        if (monitor.foreign().isNotEmpty()) shell("input tap $stopX $stopY")
        val stopping = SystemClock.elapsedRealtime()
        var goneAt: Long? = null
        while (SystemClock.elapsedRealtime() - stopping < STOP_MILLIS) {
            val now = monitor.foreign()
            if (now.isEmpty()) {
                goneAt = SystemClock.elapsedRealtime()
                break
            }
            sessions += now
            SystemClock.sleep(MONITOR_POLL_MILLIS)
        }
        val silenced = monitor.anySilenced(sessions, appearedAt, goneAt ?: SystemClock.elapsedRealtime())
        return Cycle(sessions, appearedAt, goneAt, silenced, if (goneAt == null) "the recording did not stop within ${STOP_MILLIS / 1000} s of the stop tap" else null)
    }

    companion object {
        private const val OPEN_SETTLE_MILLIS = 2_000L
        // Sogou on the Mi Pad took 3.9 s for its first voice input of a run.
        private const val APPEAR_MILLIS = 8_000L
        private const val STOP_MILLIS = 10_000L
        private const val WARM_UP_MILLIS = 2_000L
        private val IME_SHOWN = Regex("""mInputShown=true|mIsInputViewShown=true""")

        fun fromArguments(shell: (String) -> String): RealRecorder? {
            val action = SpeechDevice.argument("macawRealAction")?.takeIf { it.isNotBlank() } ?: return null
            val tap = point(SpeechDevice.argument("macawRealTap")) ?: return null
            val stop = point(SpeechDevice.argument("macawRealStop")) ?: tap
            return RealRecorder(shell, action, tap[0], tap[1], stop[0], stop[1])
        }

        private fun point(argument: String?): List<Int>? {
            return argument?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }
        }
    }
}
