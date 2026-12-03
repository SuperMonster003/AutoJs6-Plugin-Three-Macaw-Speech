package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio

import android.content.Context
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * The audio session ids of the plugin's own recordings (roadmap P15.4.1, D278): [MicrophoneSource] adds its recorder's
 * id before it starts and removes it when it releases the recorder. A removed id lingers for [LINGER_MILLIS], so a
 * recording configuration the system reports a moment after the release is still known as the plugin's own. The
 * configurations of other apps keep `clientAudioSessionId` (their uid and package are hidden), so an id not listed
 * here is another app's recording.
 * zh-CN: 插件自己录音的音频会话 id (路线图 P15.4.1, D278): [MicrophoneSource] 在录音器启动前加入其 id, 释放录音器时移除. 移除的 id 再保留
 * [LINGER_MILLIS], 系统在释放后片刻才报告的录音配置仍被认作插件自己的. 其他应用的录音配置保留 `clientAudioSessionId` (uid 与包名被隐藏), 因此不在
 * 此处的 id 就是其他应用的录音.
 */
object OwnRecordings {
    private const val LINGER_MILLIS = 3000L
    private val ids = HashMap<Int, Long>()

    @Synchronized
    fun add(id: Int) {
        ids[id] = Long.MAX_VALUE
    }

    @Synchronized
    fun remove(id: Int) {
        if (id in ids) ids[id] = SystemClock.elapsedRealtime() + LINGER_MILLIS
    }

    @Synchronized
    fun contains(id: Int): Boolean {
        val now = SystemClock.elapsedRealtime()
        ids.entries.removeAll { it.value <= now }
        return id in ids
    }
}

/**
 * Whether another app records (roadmap P15.4.2 - P15.4.4, D272, D278). [activeNow] asks the system once; the
 * sessions that yield to other apps [subscribe] and hear every change. The recording callback is registered only while
 * a subscriber exists, so the plugin watches nothing while no session yields (no polling). The gate of P15.4.1 measured
 * the callback within 25 ms on both phones, and never mistook the plugin's own sessions ([OwnRecordings]).
 * zh-CN: 是否有其他应用在录音 (路线图 P15.4.2 - P15.4.4, D272, D278). [activeNow] 向系统查询一次; 让出给其他应用的会话 [subscribe] 后收到每次变化.
 * 只在有订阅者时注册录音回调, 没有会让出的会话时插件不观察任何东西 (不轮询). P15.4.1 门禁在两台手机上测得回调在 25 ms 内到达, 且从未把插件自己的会话
 * 误认作其他应用 ([OwnRecordings]).
 */
class ForeignRecordings(context: Context) {

    fun interface Listener {
        /** Main thread. zh-CN: 主线程. */
        fun onForeignRecording(active: Boolean)
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<Listener>()
    private var callback: AudioManager.AudioRecordingCallback? = null
    private var active = false

    /** Another app records right now (one query). zh-CN: 此刻有其他应用在录音 (查询一次). */
    fun activeNow(): Boolean = foreign(runCatching { audio.activeRecordingConfigurations }.getOrNull().orEmpty())

    /**
     * What the subscribers heard last: another app records. A session that yields after a failed start compares it with
     * [activeNow], so a change the callback already delivered does not leave the session waiting for one more.
     * zh-CN: 订阅者最近一次收到的状态: 有其他应用在录音. 启动失败后让出的会话把它与 [activeNow] 比较, 回调已送达的变化不会让会话再等下一次变化.
     */
    val watchedActive: Boolean get() = synchronized(this) { active }

    /**
     * Adds [listener] and returns whether another app records now; the first subscriber registers the callback.
     * zh-CN: 加入 [listener] 并返回此刻是否有其他应用在录音; 第一个订阅者注册回调.
     */
    fun subscribe(listener: Listener): Boolean = synchronized(this) {
        listeners += listener
        if (callback == null) {
            val watcher = object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) = update(foreign(configs))
            }
            audio.registerAudioRecordingCallback(watcher, main)
            callback = watcher
            active = activeNow()
            Log.i(TAG, "Watching the recordings of other apps (${if (active) "one records now" else "none records"})")
        }
        active
    }

    /** The last subscriber unregisters the callback. zh-CN: 最后一个订阅者注销回调. */
    fun unsubscribe(listener: Listener) {
        synchronized(this) {
            if (!listeners.remove(listener) || listeners.isNotEmpty()) return
            callback?.let { runCatching { audio.unregisterAudioRecordingCallback(it) } }
            callback = null
            Log.i(TAG, "Stopped watching the recordings of other apps")
        }
    }

    private fun update(now: Boolean) {
        val targets = synchronized(this) {
            if (callback == null || now == active) return
            active = now
            listeners.toList()
        }
        Log.i(TAG, if (now) "Another app started recording" else "No other app records any more")
        targets.forEach { it.onForeignRecording(now) }
    }

    private fun foreign(configs: List<AudioRecordingConfiguration>): Boolean = configs.any { !OwnRecordings.contains(it.clientAudioSessionId) }

    private companion object {
        const val TAG = "MacawForeignRecordings"
    }
}
