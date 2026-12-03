package io.github.supermonster003.autojs6.plugin.three.macaw.speech.service

import android.content.Context
import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.SpeechException
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioCapture
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioCaptures
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioInput
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.EarlyAudio
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.ForeignRecordings
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.MicrophoneSource
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.model.InstalledModel
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.runtime.EngineCache
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.runtime.EngineLeases
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.runtime.KeywordEngine
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.runtime.SherpaEngines
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.AppYield
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.DictationEvents
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.DictationSession
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.MicrophoneTrouble
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.SessionState
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.SessionTable
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.SpeechWarning
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.Utterance
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.VoiceGatedKeywords
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.WakeEvents
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.WakePower
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.speaker.AudioTail
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.WakeSession
import org.autojs.plugin.speech.api.ISpeechSession
import org.autojs.plugin.speech.api.ISpeechSessionCallback
import org.autojs.plugin.speech.api.ISpeechWakeCallback
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.autojs.plugin.speech.api.SpeechLimits
import java.io.Closeable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * [DictationEvents] delivered to an `ISpeechSessionCallback` (oneway). A dead callback (the host process died) cancels
 * the session through [onDead]; [beforeEnd] runs before the `onEnd` of the session itself (not of a wake round) leaves;
 * the ready event of the session itself carries the lease [leaseId] gives (`keepLoaded`, roadmap P11.2.2).
 * zh-CN: 投递到 `ISpeechSessionCallback` (oneway) 的 [DictationEvents]. 回调已失效 (宿主进程死亡) 时经 [onDead] 取消会话; [beforeEnd]
 * 在会话本身 (而非唤醒轮次) 的 `onEnd` 发出之前运行; 会话本身的 ready 事件带 [leaseId] 给出的租约 (`keepLoaded`, 路线图 P11.2.2).
 */
internal class CallbackDictationEvents(
    private val callback: ISpeechSessionCallback,
    private val beforeEnd: () -> Unit = {},
    private val leaseId: () -> String? = { null },
    private val onDead: () -> Unit,
) : DictationEvents {
    override fun ready(sessionId: String, modelId: String, round: Int?) = send {
        callback.onReady(SpeechBundles.ready(sessionId, modelId, round, if (round == null) leaseId() else null))
    }
    override fun partial(text: String, segmentIndex: Int) = send { callback.onPartial(SpeechBundles.partial(text, segmentIndex)) }
    override fun final(utterance: Utterance) = send { callback.onFinal(SpeechBundles.utterance(utterance)) }
    override fun endpoint() = send { callback.onEndpoint() }
    override fun voiceActivity(active: Boolean) = send { callback.onVoiceActivity(SpeechBundles.activity(active)) }
    override fun warning(code: String, message: String) = send { callback.onWarning(SpeechBundles.problem(code, message)) }
    override fun error(code: String, message: String) = send { callback.onError(SpeechBundles.problem(code, message)) }
    override fun end(reason: String, text: String, round: Int?) {
        if (round == null) beforeEnd()
        send { callback.onEnd(SpeechBundles.end(reason, text, round)) }
    }

    private inline fun send(block: () -> Unit) {
        try {
            block()
        } catch (_: RemoteException) {
            onDead()
        }
    }
}

/**
 * [WakeEvents] delivered to an `ISpeechWakeCallback`; [beforeEnd] runs before `onEnd` leaves; the ready event carries the
 * lease [leaseId] gives (`keepLoaded`, roadmap P11.2.2).
 * zh-CN: 投递到 `ISpeechWakeCallback` 的 [WakeEvents]; [beforeEnd] 在 `onEnd` 发出之前运行; ready 事件带 [leaseId] 给出的租约 (`keepLoaded`,
 * 路线图 P11.2.2).
 */
internal class CallbackWakeEvents(
    private val callback: ISpeechWakeCallback,
    private val beforeEnd: () -> Unit = {},
    private val leaseId: () -> String? = { null },
    private val onDead: () -> Unit,
) : WakeEvents {
    override fun ready(sessionId: String, modelId: String) = send { callback.onReady(SpeechBundles.ready(sessionId, modelId, null, leaseId())) }
    override fun wake(keyword: String, score: Float, timestampMillis: Long, round: Int?) = send { callback.onWake(SpeechBundles.wake(keyword, score, timestampMillis, round)) }
    override fun warning(code: String, message: String) = send { callback.onWarning(SpeechBundles.problem(code, message)) }
    override fun error(code: String, message: String) = send { callback.onError(SpeechBundles.problem(code, message)) }
    override fun end(reason: String) {
        beforeEnd()
        send { callback.onEnd(SpeechBundles.end(reason, null, null)) }
    }

    /**
     * A background session paused for the session that [reason] names (contract version 3, roadmap D190).
     * zh-CN: 后台会话为 [reason] 所指的会话而暂停 (契约版本 3, 路线图 D190).
     */
    fun paused(reason: String) = send { callback.onPaused(SpeechBundles.pause(reason)) }

    /** A background session records again (roadmap D190). zh-CN: 后台会话重新录音 (路线图 D190). */
    fun resumed(reason: String) = send { callback.onResumed(SpeechBundles.pause(reason)) }

    private inline fun send(block: () -> Unit) {
        try {
            block()
        } catch (_: RemoteException) {
            onDead()
        }
    }
}

/**
 * How a session of the plugin's own entries runs (roadmap D56, D57): [takeover] silences a wake session that holds the
 * microphone instead of failing with `SESSION_BUSY`; [foreground] holds the microphone foreground service (an entry
 * that records only while a screen of the plugin or of its caller is visible does without it); [attribution] is the
 * context the recording is attributed to (the caller of the recognition service, API 31+); [recording] is called on the
 * ASR thread once such an entry without the foreground service records, which it does before the model is ready (the
 * audio waits in [EarlyAudio]). Never reachable over the contract: only in-process callers pass it.
 * zh-CN: 插件自己入口的会话如何运行 (路线图 D56, D57): [takeover] 让占用麦克风的唤醒会话静默, 而不是以 `SESSION_BUSY` 失败; [foreground] 持有麦克风
 * 前台服务 (只在插件或其调用方界面可见时录音的入口不需要); [attribution] 是录音所归属的 Context (识别服务的调用方, API 31+); 不持有前台服务的入口在模型
 * 就绪之前就开始录音 (音频在 [EarlyAudio] 中等待), 开始录音时在 ASR 线程上调用 [recording]. 契约无法传入: 只有进程内调用方会传.
 */
internal data class LocalSession(
    val takeover: Boolean = true,
    val foreground: Boolean = true,
    val attribution: Context? = null,
    val recording: (() -> Unit)? = null,
)

/**
 * `keepLoaded` of a session (roadmap P11.2.2, D184, D196): the place among the caller's leases taken when the session
 * opened, and the minutes the lease outlives the session ([SpeechLimits.KEEP_LOADED_UNTIL_RELEASED]: until `release` or
 * the death of the caller's process).
 * zh-CN: 会话的 `keepLoaded` (路线图 P11.2.2, D184, D196): 会话打开时在调用方租约中占用的位置, 以及租约比会话多保留的分钟数
 * ([SpeechLimits.KEEP_LOADED_UNTIL_RELEASED]: 直到 `release` 或调用方进程死亡).
 */
internal class KeepLoaded(val ticket: EngineLeases.Ticket, val minutes: Int)

/**
 * Ends a lease when the process of [binder] dies; [unlink] when the lease ended otherwise.
 * zh-CN: [binder] 所在进程死亡时结束租约; 租约以其他方式结束时 [unlink].
 */
internal class LeaseDeath(private val leases: EngineLeases, private val binder: IBinder) : IBinder.DeathRecipient {
    @Volatile
    var leaseId: String? = null

    override fun binderDied() {
        leaseId?.let(leases::drop)
    }

    fun unlink() {
        runCatching { binder.unlinkToDeath(this, 0) }
    }
}

/**
 * What every session Binder shares (roadmap D16): the admission slot, the death links of the host callbacks, the
 * engine leases, the microphone and its foreground service, and a cleanup that runs exactly once when the session
 * ended. Everything but the Binder entry points runs on the ASR thread. With [keep] (`keepLoaded`, roadmap P11.2.2) the
 * session's engines also become a lease of the caller when the ready event of the session leaves ([keptLease]); the
 * lease outlives the session by [KeepLoaded.minutes] and ends at once when the caller's process dies.
 * zh-CN: 每个会话 Binder 共有的部分 (路线图 D16): 准入位置, 宿主回调的死亡监听, 引擎租约, 麦克风及其前台服务, 以及会话结束时恰好运行一次的清理.
 * 除 Binder 入口外, 一切都在 ASR 线程上运行. 带 [keep] (`keepLoaded`, 路线图 P11.2.2) 时, 会话本身的 ready 事件发出时会话的引擎也成为调用方的
 * 租约 ([keptLease]); 租约比会话多保留 [KeepLoaded.minutes], 调用方进程死亡时立即结束.
 */
internal abstract class SessionBinder(
    protected val runtime: SpeechRuntime,
    protected val slot: SessionTable.Slot,
    private val callbacks: List<IBinder>,
    private val attribution: Context? = null,
    private val keep: KeepLoaded? = null,
) : ISpeechSession.Stub(), IBinder.DeathRecipient, MicrophoneService.Listener {

    protected val leases = ArrayList<EngineCache.Lease<out Closeable>>()
    private var keptLeaseId: String? = null
    private val cleaned = AtomicBoolean(false)
    private val freed = AtomicBoolean(false)
    private val pending = AtomicLong(0)
    private val pendingLock = ReentrantLock()
    private val drained = pendingLock.newCondition()
    private var microphone: AudioCapture? = null
    private var foreground = false
    private var behindWarned = false

    // The startup log (roadmap P11.1.1, [StartupTiming]). zh-CN: 启动日志 (路线图 P11.1.1, [StartupTiming]).
    private val openedAt = SystemClock.elapsedRealtime()
    private var loadMillis = 0L
    private var queueMillis = 0L

    protected abstract val isEnded: Boolean
    protected abstract fun accept(samples: FloatArray)
    protected abstract fun stopSession(discard: Boolean)
    protected abstract fun failSession(code: String, message: String)
    protected abstract fun warn(code: String, message: String)

    fun link() {
        callbacks.forEach { binder ->
            try {
                binder.linkToDeath(this, 0)
            } catch (_: RemoteException) {
                binderDied()
            }
        }
    }

    /** Starts the microphone foreground service while the plugin still has the host's capability (Q5 (a)). zh-CN: 趁插件仍有宿主能力时启动麦克风前台服务. */
    fun holdForeground() {
        foreground = true
        MicrophoneService.acquire(runtime.context, this)
    }

    override fun onRefused(reason: String) {
        onAsr {
            warn(SpeechErrorCodes.PERMISSION_DENIED, "Android refused the microphone foreground service of 3-Macaw Speech ($reason); recording may be silenced while AutoJs6 is in the background")
        }
    }

    override fun binderDied() {
        onAsr {
            stopSession(discard = true)
            cleanup()
        }
    }

    /** Loads on the loader thread, then continues on the ASR thread; a failure ends the session. zh-CN: 在加载线程上加载, 再在 ASR 线程上继续; 失败即结束会话. */
    protected fun loadThen(load: () -> List<EngineCache.Lease<out Closeable>>, then: () -> Unit) {
        val queuedAt = SystemClock.elapsedRealtime()
        runtime.load {
            val loadStarted = SystemClock.elapsedRealtime()
            queueMillis = loadStarted - queuedAt
            val acquired = try {
                load().also { loadMillis = SystemClock.elapsedRealtime() - loadStarted }
            } catch (e: SpeechException) {
                onAsr { fail(e.code, e.message ?: e.code) }
                return@load
            } catch (e: Throwable) {
                onAsr { fail(SpeechErrorCodes.ENGINE_FAILED, "Loading the model failed: ${e.message ?: e.javaClass.simpleName}") }
                return@load
            }
            onAsr {
                leases += acquired
                if (isEnded || cleaned.get()) {
                    cleanup()
                    return@onAsr
                }
                try {
                    then()
                } catch (e: SpeechException) {
                    fail(e.code, e.message ?: e.code)
                } catch (e: RuntimeException) {
                    fail(SpeechErrorCodes.ENGINE_FAILED, "Starting the session failed: ${e.message ?: e.javaClass.simpleName}")
                }
                if (isEnded) cleanup()
            }
        }
    }

    /**
     * The `keepLoaded` lease for the ready event of the session itself (ASR thread): granted on the first call from the
     * engines the session holds, so a session that fails before it is ready leaves none; null without `keepLoaded`.
     * zh-CN: 会话本身 ready 事件所带的 `keepLoaded` 租约 (ASR 线程): 首次调用时用会话持有的引擎发放, 因此就绪之前失败的会话不留下租约; 没有
     * `keepLoaded` 时为 null.
     */
    protected fun keptLease(): String? {
        val keep = keep ?: return null
        keptLeaseId?.let { return it }
        if (leases.isEmpty() || cleaned.get()) return null
        val holder = callbacks.first()
        val death = LeaseDeath(runtime.leases, holder)
        val id = keep.ticket.grant(leases.first().key.modelId, leases.map { runtime.engines.share(it) }, death::unlink)
        death.leaseId = id
        keptLeaseId = id
        try {
            holder.linkToDeath(death, 0)
        } catch (_: RemoteException) {
            runtime.leases.drop(id)
        }
        return id
    }

    /**
     * Logs how long the session took to become ready at [readyAt] and, at [recordingAt], to record (roadmap P11.1.1).
     * zh-CN: 记录会话在 [readyAt] 就绪, 在 [recordingAt] 开始录音各用了多久 (路线图 P11.1.1).
     */
    protected fun logStartup(id: String, readyAt: Long, recordingAt: Long?) {
        val recording = recordingAt?.let { ", recording ${it - openedAt} ms" }.orEmpty()
        StartupTiming.log("Session $id ready ${readyAt - openedAt} ms after it was opened$recording (engines $loadMillis ms after $queueMillis ms in the loader queue)")
    }

    /** True while the microphone records for this session. zh-CN: 麦克风正在为本会话录音. */
    protected val recording: Boolean get() = microphone != null

    /** The microphone's read step (roadmap P8.1). zh-CN: 麦克风的读取步长 (路线图 P8.1). */
    protected open val frameSamples: Int get() = MicrophoneSource.FRAME_SAMPLES

    /**
     * The capture of this session: a recording of its own, or a member of the recording the background holders share
     * (roadmap D228). zh-CN: 本会话的采集: 自己的一路录音, 或后台持有者共用录音中的一员 (路线图 D228).
     */
    protected open fun openCapture(listener: MicrophoneSource.Listener, frameSamples: Int): AudioCapture = AudioCaptures.open(listener, attribution, frameSamples)

    /**
     * The contract version the request was stamped with: `MICROPHONE_BUSY` only answers version 3 (roadmap D272).
     * zh-CN: 请求所带的契约版本: `MICROPHONE_BUSY` 只应答版本 3 (路线图 D272).
     */
    protected open val callVersion: Int get() = SpeechContract.CALL_VERSION_1

    /**
     * The session would yield to another app now instead of failing (roadmap D278): a wake session with `autoYield`
     * outside a `thenListen` round. ASR thread. zh-CN: 会话此刻会让给其他应用而不是报错 (路线图 D278): 开着 `autoYield` 且不在
     * `thenListen` 轮次中的唤醒会话. ASR 线程.
     */
    protected open fun canYieldToApp(): Boolean = false

    /** Another app holds the microphone: the session yields to it (ASR thread). zh-CN: 其他应用占着麦克风: 会话让给它 (ASR 线程). */
    protected open fun yieldToApp() = Unit

    /** The microphone and the slot were freed (ASR thread, once). zh-CN: 麦克风与准入位置已释放 (ASR 线程, 一次). */
    protected open fun onMicrophoneFreed() = Unit

    /**
     * Starts recording into [accept] (ASR thread). A recorder that does not open while another app records fails with
     * `MICROPHONE_BUSY` (version 3) or makes a session that yields to other apps yield (roadmap D272, D278).
     * zh-CN: 开始录音并交给 [accept] (ASR 线程). 有其他应用在录音而录音器打不开时以 `MICROPHONE_BUSY` (版本 3) 失败, 会让给其他应用的会话则让出
     * (路线图 D272, D278).
     */
    protected fun startMicrophone() {
        lateinit var source: AudioCapture
        source = openCapture(object : MicrophoneSource.Listener {
            override fun onAudio(samples: FloatArray) = enqueue(samples, microphone = true)

            override fun onSilenced(silenced: Boolean) {
                if (silenced) onAsr { silenced(source) }
            }

            override fun onFailure(error: SpeechException) = onAsr { fail(error.code, error.message ?: error.code) }
        }, frameSamples)
        try {
            source.start()
        } catch (e: SpeechException) {
            if (e.code != SpeechErrorCodes.ENGINE_FAILED) throw e
            val verdict = trouble(MicrophoneTrouble.Problem.OPEN_FAILED, e.code, e.message ?: e.code)
            if (verdict.action == MicrophoneTrouble.Action.YIELD) {
                Log.i(TAG, "The microphone did not open while another app records; the session yields to it")
                yieldToApp()
                return
            }
            throw SpeechException(verdict.code, verdict.message, e)
        }
        microphone = source
    }

    /**
     * Android silences the recording of [source] (roadmap D272): the old warning without another app, `MICROPHONE_BUSY`
     * or a yield while one records. ASR thread. zh-CN: Android 让 [source] 的录音静默 (路线图 D272): 没有其他应用时是原来的警告, 有其他应用
     * 在录音时是 `MICROPHONE_BUSY` 或让出. ASR 线程.
     */
    private fun silenced(source: AudioCapture) {
        if (isEnded || microphone !== source) return
        val verdict = trouble(MicrophoneTrouble.Problem.SILENCED, SpeechErrorCodes.PERMISSION_DENIED, SILENCED_WITHOUT_CAPABILITY)
        if (verdict.action == MicrophoneTrouble.Action.YIELD) {
            Log.i(TAG, "Android silences the microphone while another app records; the session yields to it")
            yieldToApp()
        } else {
            warn(verdict.code, verdict.message)
        }
    }

    private fun trouble(problem: MicrophoneTrouble.Problem, code: String, message: String): MicrophoneTrouble.Verdict =
        MicrophoneTrouble.decide(problem, runtime.foreignRecordings.activeNow(), callVersion, canYieldToApp(), code, message)

    /** Stops recording; frames already queued still reach [accept] (ASR thread). zh-CN: 停止录音; 已排队的帧仍会交给 [accept] (ASR 线程). */
    protected fun stopMicrophone() {
        microphone?.stop()
        microphone = null
    }

    /**
     * Queues 16 kHz audio for the ASR thread. External feeds wait while more than [MAX_PENDING_SAMPLES] are queued
     * (back pressure for a host that feeds faster than the device decodes); microphone frames are dropped instead,
     * with one warning.
     * zh-CN: 把 16 kHz 音频排入 ASR 线程. 排队超过 [MAX_PENDING_SAMPLES] 时外部输入等待 (宿主送入快于设备解码时的背压); 麦克风帧则被丢弃, 并给出一次警告.
     */
    protected fun enqueue(samples: FloatArray, microphone: Boolean) {
        if (pending.get() > MAX_PENDING_SAMPLES) {
            if (microphone) {
                if (!behindWarned) {
                    behindWarned = true
                    onAsr { warn(SpeechErrorCodes.ENGINE_FAILED, "Recognition falls behind the microphone; audio was dropped") }
                }
                return
            }
            var left = TimeUnit.MILLISECONDS.toNanos(FEED_WAIT_MILLIS)
            pendingLock.withLock {
                while (pending.get() > MAX_PENDING_SAMPLES && !isEnded && left > 0) left = drained.awaitNanos(left)
            }
        }
        pending.addAndGet(samples.size.toLong())
        onAsr {
            try {
                if (!isEnded) accept(samples)
                if (isEnded) cleanup()
            } finally {
                pending.addAndGet(-samples.size.toLong())
                pendingLock.withLock { drained.signalAll() }
            }
        }
    }

    protected fun fail(code: String, message: String) {
        failSession(code, message)
        cleanup()
    }

    protected fun onAsr(block: () -> Unit) {
        try {
            runtime.asr.execute(guarded(block))
        } catch (e: RejectedExecutionException) {
            Log.w(TAG, "ASR thread is gone: $e")
        }
    }

    /** [onAsr] after [delayMillis]; null when the ASR thread is gone. zh-CN: [delayMillis] 之后的 [onAsr]; ASR 线程已不在时为 null. */
    protected fun onAsrAfter(delayMillis: Long, block: () -> Unit): ScheduledFuture<*>? = try {
        runtime.asr.schedule(guarded(block), delayMillis, TimeUnit.MILLISECONDS)
    } catch (e: RejectedExecutionException) {
        Log.w(TAG, "ASR thread is gone: $e")
        null
    }

    /**
     * Runs [block] on the ASR thread and waits for it, at most [AWAIT_MILLIS] (a Binder entry whose answer must see the
     * change, roadmap D275). zh-CN: 在 ASR 线程上运行 [block] 并等待, 最多 [AWAIT_MILLIS] (其应答必须体现改动的 Binder 入口, 路线图 D275).
     */
    protected fun awaitAsr(block: () -> Unit) {
        if (Thread.currentThread().name == SpeechRuntime.ASR_THREAD) {
            guarded(block).run()
            return
        }
        val done = CountDownLatch(1)
        try {
            runtime.asr.execute(guarded { try { block() } finally { done.countDown() } })
        } catch (e: RejectedExecutionException) {
            Log.w(TAG, "ASR thread is gone: $e")
            return
        }
        if (!done.await(AWAIT_MILLIS, TimeUnit.MILLISECONDS)) Log.w(TAG, "The ASR thread did not answer within $AWAIT_MILLIS ms")
    }

    private fun guarded(block: () -> Unit) = Runnable {
        try {
            block()
        } catch (t: Throwable) {
            Log.e(TAG, "Session task failed", t)
            runCatching { failSession(SpeechErrorCodes.INTERNAL, t.message ?: t.javaClass.simpleName) }
            cleanup()
        }
    }

    /**
     * Stops recording and frees the microphone foreground service and the admission slot (ASR thread, once). It runs
     * before the terminal `onEnd` leaves, so a client that opens its next session as soon as it sees the end finds the
     * microphone free: a script's `speech.wake` 43 ms after a `speech.listen` ended failed with `SESSION_BUSY` on a Sony
     * XQ-AT72 (roadmap P6.3 smoke run) when this happened only in [cleanup]. The engine leases stay until [cleanup]: the
     * session still closes its recognizer stream after the end.
     * zh-CN: 停止录音并释放麦克风前台服务与准入位置 (ASR 线程, 一次). 它在终结的 `onEnd` 发出之前运行, 客户端一看到结束就打开下一个会话时麦克风已空闲:
     * 只在 [cleanup] 中释放时, Sony XQ-AT72 上脚本在 `speech.listen` 结束 43 ms 后打开的 `speech.wake` 以 `SESSION_BUSY` 失败 (路线图 P6.3
     * 冒烟). 引擎租约留到 [cleanup]: 会话在结束之后仍要关闭识别流.
     */
    protected fun freeMicrophone() {
        if (!freed.compareAndSet(false, true)) return
        microphone?.stop()
        microphone = null
        if (foreground) MicrophoneService.release(this)
        runtime.sessions.release(slot)
        onMicrophoneFreed()
    }

    /** Releases everything the session held; runs once, on the ASR thread. zh-CN: 释放会话持有的一切; 只在 ASR 线程上运行一次. */
    protected fun cleanup() {
        if (!cleaned.compareAndSet(false, true)) return
        freeMicrophone()
        callbacks.forEach { runCatching { it.unlinkToDeath(this, 0) } }
        leases.forEach { runCatching { it.close() } }
        leases.clear()
        keep?.let { keep ->
            val id = keptLeaseId
            when {
                id == null -> keep.ticket.cancel()
                keep.minutes != SpeechLimits.KEEP_LOADED_UNTIL_RELEASED -> runtime.leases.expireAfter(id, keep.minutes)
            }
        }
    }

    // ISpeechSession: the entry points post to the ASR thread.

    override fun finish() = onAsr {
        stopSession(discard = false)
        cleanup()
    }

    override fun cancel() = onAsr {
        stopSession(discard = true)
        cleanup()
    }

    override fun isActive(): Boolean = !isEnded

    /**
     * `pause()` / `resume()` of contract version 3 are for wake sessions (roadmap D275); the host never sends them to a
     * dictation. zh-CN: 契约版本 3 的 `pause()` / `resume()` 只用于唤醒会话 (路线图 D275); 宿主从不对听写会话调用.
     */
    override fun pause(options: Bundle?): Bundle =
        SpeechBundles.failure(SpeechErrorCodes.INVALID_OPTIONS, "pause() is for wake sessions", SpeechContract.CALL_VERSION_3)

    override fun resume(options: Bundle?): Bundle =
        SpeechBundles.failure(SpeechErrorCodes.INVALID_OPTIONS, "resume() is for wake sessions", SpeechContract.CALL_VERSION_3)

    protected fun closed(): Nothing = throw SpeechBundles.thrown(SpeechErrorCodes.SESSION_CLOSED, "The session has ended")

    companion object {
        const val TAG = "MacawSessions"

        /** About 16 s of 16 kHz audio queued for the ASR thread. zh-CN: 排给 ASR 线程的约 16 秒 16 kHz 音频. */
        const val MAX_PENDING_SAMPLES = 256_000L
        private const val FEED_WAIT_MILLIS = 25_000L
        private const val AWAIT_MILLIS = 3_000L
        private const val SILENCED_WITHOUT_CAPABILITY =
            "Android silences the microphone of 3-Macaw Speech: it has no microphone capability while AutoJs6 is in the background without one"
    }
}

/**
 * A dictation session (`openSession`, roadmap P3.2): microphone or external PCM, streaming or offline model.
 * zh-CN: 听写会话 (`openSession`, 路线图 P3.2): 麦克风或外部 PCM, 流式或离线模型.
 */
internal class DictationBinder(
    runtime: SpeechRuntime,
    slot: SessionTable.Slot,
    callback: ISpeechSessionCallback,
    private val external: Boolean,
    private val foreground: Boolean,
    attribution: Context?,
    private val recordingStarted: (() -> Unit)? = null,
    keep: KeepLoaded? = null,
    private val requestVersion: Int = SpeechContract.CALL_VERSION_1,
    makeSession: (DictationEvents) -> DictationSession,
) : SessionBinder(runtime, slot, listOf(callback.asBinder()), attribution, keep) {

    override val callVersion: Int get() = requestVersion

    private val session: DictationSession = makeSession(CallbackDictationEvents(callback, beforeEnd = { freeMicrophone() }, leaseId = { keptLease() }) { binderDied() })
    private val early = EarlyAudio()

    override val isEnded: Boolean get() = session.isEnded

    /**
     * Loads the model, then starts the dictation. A plugin entry without the foreground service (the sheets, the
     * recognition service, the tryout screen) records at once and keeps the audio until the dictation exists, so a word
     * spoken as the sheet appears is not lost while the model loads. A client's microphone session starts recording
     * once the model is loaded and sends `ready` when the recorder runs (roadmap P13, D233): a client that shows
     * "listening" on `ready` never asks for speech the microphone cannot hear yet, and a recorder that fails to start
     * ends the session with `error` before any `ready`, as a model that fails to load does.
     * zh-CN: 加载模型后开始听写. 不持有前台服务的插件入口 (弹层, 识别服务, 试听试说页) 立即录音并保留音频直到听写建立, 因此弹层出现时说出的字不会在模型
     * 加载期间丢失. 客户端的麦克风会话在模型加载完成后开始录音, 录音器运行后才发出 `ready` (路线图 P13, D233): 收到 `ready` 才显示 "正在听" 的客户端
     * 不会在麦克风还听不到时请用户说话; 录音器启动失败时会话以 `error` 结束且之前没有 `ready`, 与模型加载失败相同.
     */
    fun open(model: InstalledModel, warnings: List<SpeechWarning>) {
        link()
        if (!external && foreground) holdForeground()
        val options = session.options
        val recordEarly = !external && !foreground
        // Queued after a yielding wake session stops its recording (D57): both run on the ASR thread.
        if (recordEarly) onAsr { startRecording() }
        loadThen({ runtime.acquireRecognition(model, options.language, options.hotwords.isNotEmpty(), options.punctuation) }) {
            val engine = leases.first().engine
            val punctuator = runtime.punctuator(model, leases)
            var recordingAt: Long? = null
            if (!external && !recording && !isEnded) {
                // Frames reach accept() on this thread after this block, when the session is active.
                startMicrophone()
                recordingAt = SystemClock.elapsedRealtime()
            }
            session.start(model.modelId) { sink -> runtime.dictation(engine, options, sink, punctuator) }
            val readyAt = SystemClock.elapsedRealtime()
            warnings.forEach { session.warning(it.code, it.message) }
            if (external || session.isEnded) {
                logStartup(session.id, readyAt, recordingAt)
                return@loadThen
            }
            early.drain { if (!session.isEnded) session.accept(it) }
            logStartup(session.id, readyAt, recordingAt ?: SystemClock.elapsedRealtime())
        }
    }

    private fun startRecording() {
        if (isEnded) return
        try {
            startMicrophone()
        } catch (e: SpeechException) {
            fail(e.code, e.message ?: e.code)
            return
        }
        recordingStarted?.invoke()
    }

    override fun accept(samples: FloatArray) {
        if (session.state == SessionState.PENDING) early.add(samples) else session.accept(samples)
    }

    override fun stopSession(discard: Boolean) = if (discard) session.cancel() else session.finish()

    override fun failSession(code: String, message: String) = session.fail(code, message)

    override fun warn(code: String, message: String) = session.warning(code, message)

    override fun feed(pcm16: ByteArray?) {
        if (!external) throw SpeechBundles.thrown(SpeechErrorCodes.INVALID_OPTIONS, "feed() is for sessions opened with source \"external\"")
        if (session.isEnded) closed()
        val bytes = pcm16 ?: return
        if (bytes.size > SpeechLimits.MAX_FEED_BYTES) throw SpeechBundles.thrown(SpeechErrorCodes.LIMIT_EXCEEDED, "One feed() takes at most ${SpeechLimits.MAX_FEED_BYTES} bytes, not ${bytes.size}")
        if (bytes.size % 2 != 0) throw SpeechBundles.thrown(SpeechErrorCodes.INVALID_OPTIONS, "PCM16 audio has an even byte count, not ${bytes.size}")
        if (bytes.isEmpty()) return
        enqueue(AudioInput.pcm16(bytes), microphone = false)
    }

    override fun snapshot(): Bundle = SpeechBundles.snapshot(session.id, session.state.wire, session.modelId, session.text)

    override fun finishRound(discard: Boolean) = Unit
}

/**
 * A wake session (`openWakeSession`, roadmap P3.4): keyword spotting on the microphone and, with `thenListen`, one
 * dictation round per hit on the same audio, on a second recognizer lease. Roadmap D57: while no round runs, a
 * dictation of the plugin's own entries may take the microphone over; the session then stops recording, reports
 * nothing and records again when the takeover is released (the microphone foreground service stays held throughout).
 * The resident wake word (roadmap D76) is the same session as the background holder of the session table, without the
 * microphone foreground service of its own ([foreground] false): every microphone session silences it the same way. Its
 * [power] saving mode (roadmap P8.1, D128) puts the silero VAD before the keyword spotter and reads longer microphone
 * frames; script wake sessions keep [WakePower.OFF]. Its [tail] receives every frame before the spotter, for the speaker
 * check of a hit (roadmap P8.3, D139).
 * zh-CN: 唤醒会话 (`openWakeSession`, 路线图 P3.4): 在麦克风上检测关键词; 有 `thenListen` 时每次命中在同一音频上进行一轮听写, 使用第二个识别器租约.
 * 路线图 D57: 没有轮次进行时, 插件自己入口的听写可以接管麦克风; 此时会话停止录音, 不报告任何事件, 接管释放后重新录音 (期间一直持有麦克风前台服务).
 * 常驻唤醒 (路线图 D76) 是同一种会话, 作为会话表的后台持有者, 不另持麦克风前台服务 ([foreground] 为 false): 任何麦克风会话都以同样方式让它静默.
 * 它的省电模式 [power] (路线图 P8.1, D128) 在唤醒词检测器之前加 silero VAD, 并以更长的帧读取麦克风; 脚本的唤醒会话保持 [WakePower.OFF]. 它的 [tail]
 * 在检测器之前收到每一帧, 供命中时的说话人检查使用 (路线图 P8.3, D139).
 */
internal class WakeBinder(
    runtime: SpeechRuntime,
    slot: SessionTable.Slot,
    callback: ISpeechWakeCallback,
    listenCallback: ISpeechSessionCallback?,
    private val foreground: Boolean = true,
    private val power: WakePower = WakePower.OFF,
    private val tail: AudioTail? = null,
    keep: KeepLoaded? = null,
    private val requestVersion: Int = SpeechContract.CALL_VERSION_1,
    autoYield: Boolean = false,
    makeSession: (WakeEvents, DictationEvents?) -> WakeSession,
) : SessionBinder(runtime, slot, listOfNotNull(callback.asBinder(), listenCallback?.asBinder()), keep = keep), SessionTable.Yielding {

    private val wakeEvents = CallbackWakeEvents(callback, beforeEnd = { freeMicrophone() }, leaseId = { keptLease() }) { binderDied() }

    private val session: WakeSession = makeSession(wakeEvents, listenCallback?.let { listen -> CallbackDictationEvents(listen) { binderDied() } })

    private var gate: VoiceGatedKeywords? = null
    private var gateLogged = 0L

    /** Why the session is paused (roadmap D190), set with the table locked. zh-CN: 会话暂停的原因 (路线图 D190), 在会话表加锁时设置. */
    @Volatile
    private var pauseReason = SessionTable.REASON_LISTEN

    /** The script saw `paused` and not yet `resumed` (ASR thread). zh-CN: 脚本已收到 `paused` 而尚未收到 `resumed` (ASR 线程). */
    private var pauseReported = false

    /** The hold the resident wake word's service last heard (ASR thread). zh-CN: 常驻唤醒的服务最近收到的保持 (ASR 线程). */
    private var reportedHold: String? = null

    /**
     * Yielding to other apps (roadmap D278), null without `autoYield`. ASR thread.
     * zh-CN: 让给其他应用 (路线图 D278), 没有 `autoYield` 时为 null. ASR 线程.
     */
    private val appYield: AppYield? = if (autoYield) AppYield() else null
    private val foreignListener = ForeignRecordings.Listener { active -> onAsr { foreignRecording(active) } }
    private val watchLock = Any()
    private var watching = false
    private var unwatched = false

    @Volatile
    private var lift: ScheduledFuture<*>? = null

    /** A `thenListen` round of this background holder holds the microphone (D229, ASR thread). zh-CN: 本后台持有者的 `thenListen` 轮次占用麦克风. */
    private var rounding = false

    override val isEnded: Boolean get() = session.isEnded

    override val frameSamples: Int get() = power.frameSamples

    override val callVersion: Int get() = requestVersion

    fun open(keywordModel: InstalledModel, buffer: String, listenModel: InstalledModel?) {
        link()
        // The resident wake word runs inside its own microphone foreground service (roadmap D75).
        if (foreground) holdForeground()
        runtime.sessions.yieldable(slot, this)
        // Before the models load: a session opened while another app records starts yielding (roadmap D278).
        if (appYield != null) onAsr { watchOtherApps() }
        val listen = session.options.thenListen
        loadThen({
            val acquired = ArrayList<EngineCache.Lease<out Closeable>>()
            try {
                acquired += runtime.acquireKeywords(keywordModel)
                if (listen != null && listenModel != null) {
                    acquired += runtime.acquireRecognition(listenModel, listen.language, listen.hotwords.isNotEmpty(), listen.punctuation)
                }
            } catch (t: Throwable) {
                acquired.forEach { runCatching { it.close() } }
                throw t
            }
            acquired
        }) {
            val spotter = leases.first().engine as KeywordEngine
            val stream = spotter.stream(buffer, session.options.keywords.size).let { stream ->
                if (!power.voiceGate) return@let stream
                val vad = if (power.silero) SherpaEngines.vad(runtime.context.assets, SpeechRuntime.SESSION_VAD) else null
                VoiceGatedKeywords(stream, vad).also { gate = it }
            }
            val mode = if (!power.voiceGate) "off" else if (power.silero) "on (silero)" else "on"
            Log.i(TAG, "Wake session ${session.id}: voice gate $mode, ${power.frameMillis} ms frames")
            val asr = leases.getOrNull(1)?.engine
            val punctuator = listenModel?.let { runtime.punctuator(it, leases) }
            session.start(
                keywordModel.modelId,
                stream,
                listenModel?.modelId,
                if (listen != null && asr != null) { sink -> runtime.dictation(asr, listen, sink, punctuator) } else null,
            )
            val readyAt = SystemClock.elapsedRealtime()
            // A takeover that came while the models loaded keeps the microphone until it is released (D57); a background
            // session reserved while the microphone was in use starts paused and says so after its ready (D190), as does a
            // session held meanwhile (D275, D278).
            if (!session.isEnded && !session.suspended) startMicrophone()
            if (session.suspended) syncReport(session.holdReasons.firstOrNull() ?: pauseReason)
            logStartup(session.id, readyAt, if (recording) SystemClock.elapsedRealtime() else null)
        }
    }

    /**
     * A background holder records in the recording the background holders share (roadmap D228).
     * zh-CN: 后台持有者在后台持有者共用的录音中录音 (路线图 D228).
     */
    override fun openCapture(listener: MicrophoneSource.Listener, frameSamples: Int): AudioCapture =
        if (slot.background) runtime.backgroundCapture.member(listener, frameSamples) else super.openCapture(listener, frameSamples)

    /**
     * Roadmap D57 / D76 / D190, with the session table locked. A background session that already ended never holds a
     * reservation up. zh-CN: 路线图 D57 / D76 / D190, 调用时会话表已加锁. 已结束的后台会话从不阻挡预留.
     */
    override fun yieldMicrophone(reason: String): Boolean {
        if (slot.background && session.isEnded) return true
        if (!session.yieldToTakeover()) return false
        pauseReason = reason
        Log.i(TAG, "Wake session ${session.id} yields the microphone (${if (slot.background) "background, " else ""}$reason)")
        onAsr {
            stopMicrophone()
            syncReport(reason)
        }
        return true
    }

    /**
     * The session that [reason] names ended. A hold of D275 / D278 keeps the session paused (roadmap D276), without
     * `resumed`. zh-CN: [reason] 所指的会话已结束. D275 / D278 的保持使会话继续暂停 (路线图 D276), 不发 `resumed`.
     */
    override fun resumeMicrophone(reason: String) = onAsr {
        if (session.isEnded) return@onAsr
        if (!session.resumeAfterTakeover()) {
            Log.i(TAG, "Wake session ${session.id} stays paused after $reason (${session.holdReasons.joinToString()})")
            return@onAsr
        }
        Log.i(TAG, "Wake session ${session.id} resumes after $reason")
        recordAgain(reason)
    }

    /**
     * Records and spots again once every pause was lifted, for [reason] (ASR thread). The audio before the pause belongs
     * to nobody who could say the wake word now (roadmap D139).
     * zh-CN: 全部暂停解除后因 [reason] 重新录音与检测 (ASR 线程). 暂停之前的音频不属于此刻可能说出唤醒词的人 (路线图 D139).
     */
    private fun recordAgain(reason: String) {
        tail?.clear()
        syncReport(reason)
        if (session.state != SessionState.ACTIVE || recording) return
        try {
            startMicrophone()
        } catch (e: SpeechException) {
            fail(e.code, e.message ?: e.code)
        }
    }

    /**
     * `paused` / `resumed` on the change between recording and not recording, with the [reason] that caused it (roadmap
     * D190, D275), once the script saw the session ready. A background session reports every pause, a foreground one only
     * the holds of `script` and `app` (the takeovers of D57 stay silent). The resident wake word's own service hears the
     * first hold whenever it changes, for its notification. ASR thread.
     * zh-CN: 在录音与不录音之间转换时发 `paused` / `resumed`, [reason] 为引起转换的来源 (路线图 D190, D275), 只在脚本已见到就绪之后发. 后台会话报告
     * 每一次暂停, 前台会话只报告 `script` 与 `app` 的保持 (D57 的接管仍不发). 常驻唤醒自己的服务在第一个保持改变时收到它, 用于通知. ASR 线程.
     */
    private fun syncReport(reason: String) {
        if (session.state != SessionState.ACTIVE) return
        if (slot.resident) {
            val hold = session.holdReasons.firstOrNull()
            if (hold == reportedHold) return
            reportedHold = hold
            if (hold != null) wakeEvents.paused(hold) else wakeEvents.resumed(reason)
            return
        }
        val paused = if (slot.background) session.suspended else session.held
        if (paused == pauseReported) return
        pauseReported = paused
        if (paused) wakeEvents.paused(reason) else wakeEvents.resumed(reason)
    }

    /**
     * Holds the session for [reason] (roadmap D275, D278): stops the recording (a background session leaves the shared
     * recording), keeps the microphone foreground service and lends the microphone of the table to any new reservation.
     * False after the end and while a `thenListen` round runs. ASR thread.
     * zh-CN: 因 [reason] 保持暂停 (路线图 D275, D278): 停止录音 (后台会话退出共用录音), 保留麦克风前台服务, 并把会话表的麦克风借给任何新的预留.
     * 会话结束后或 `thenListen` 轮次进行中返回 false. ASR 线程.
     */
    private fun holdFor(reason: String): Boolean {
        if (!session.hold(reason)) return false
        stopMicrophone()
        runtime.sessions.setHeld(slot, true)
        Log.i(TAG, "Wake session ${session.id} is held ($reason)")
        syncReport(reason)
        return true
    }

    /** Lifts the hold of [reason]; records again when nothing else pauses the session. ASR thread. zh-CN: 解除 [reason] 的保持; 没有其他暂停时重新录音. ASR 线程. */
    private fun releaseHold(reason: String) {
        val free = session.release(reason)
        runtime.sessions.setHeld(slot, session.held)
        if (free) {
            Log.i(TAG, "Wake session ${session.id}: the hold of $reason is lifted")
            recordAgain(reason)
        } else {
            syncReport(reason)
        }
    }

    /**
     * `pause()` (roadmap D275): a `thenListen` round in progress ends first with its final, then the session is held for
     * `script`. ASR thread. zh-CN: `pause()` (路线图 D275): 进行中的 `thenListen` 轮次先以其定稿结束, 再因 `script` 保持暂停. ASR 线程.
     */
    private fun pauseForScript() {
        if (session.currentRound != null) {
            session.finishRound(discard = false)
            syncRound()
        }
        holdFor(SpeechContract.PAUSE_REASON_SCRIPT)
    }

    override fun pause(options: Bundle?): Bundle = scripted { pauseForScript() }

    override fun resume(options: Bundle?): Bundle = scripted { releaseHold(SpeechContract.PAUSE_REASON_SCRIPT) }

    /** A call after the end does nothing and fails nothing (roadmap D275). zh-CN: 结束后的调用不做事也不报错 (路线图 D275). */
    private fun scripted(block: () -> Unit): Bundle {
        if (!session.isEnded) awaitAsr { if (!session.isEnded) block() }
        return SpeechBundles.answer(SpeechContract.CALL_VERSION_3)
    }

    /**
     * Starts watching the recordings of other apps (roadmap D278), never after the microphone was freed. ASR thread.
     * zh-CN: 开始观察其他应用的录音 (路线图 D278), 麦克风释放之后不再开始. ASR 线程.
     */
    private fun watchOtherApps() {
        if (appYield == null || session.isEnded) return
        val active = synchronized(watchLock) {
            if (watching || unwatched) return
            watching = true
            runtime.foreignRecordings.subscribe(foreignListener)
        }
        if (active) foreignRecording(true)
    }

    /** Another app started recording ([active]) or every one stopped. ASR thread. zh-CN: 其他应用开始录音 ([active]) 或全部停止. ASR 线程. */
    private fun foreignRecording(active: Boolean) {
        val yielding = appYield ?: return
        if (session.isEnded) return
        applyYield(yielding.observe(active, SystemClock.elapsedRealtime(), canHold = session.currentRound == null))
    }

    /** Applies [step] and schedules the pending lift. ASR thread. zh-CN: 执行 [step] 并安排待执行的解除. ASR 线程. */
    private fun applyYield(step: AppYield.Step) {
        when (step) {
            AppYield.Step.HOLD -> holdFor(SpeechContract.PAUSE_REASON_APP)
            AppYield.Step.LIFT -> releaseHold(SpeechContract.PAUSE_REASON_APP)
            AppYield.Step.NONE -> Unit
        }
        lift?.cancel(false)
        lift = null
        val yielding = appYield ?: return
        val at = yielding.liftAt() ?: return
        lift = onAsrAfter((at - SystemClock.elapsedRealtime()).coerceAtLeast(0)) {
            if (!session.isEnded) applyYield(yielding.due(SystemClock.elapsedRealtime()))
        }
    }

    /** A round ended while another app records: the session yields now (roadmap D278). zh-CN: 轮次结束时其他应用仍在录音: 会话此刻让出 (路线图 D278). */
    private fun retryYield() {
        val yielding = appYield ?: return
        if (!yielding.foreign || yielding.held || session.currentRound != null || session.isEnded) return
        applyYield(yielding.retry(SystemClock.elapsedRealtime()))
    }

    override fun canYieldToApp(): Boolean = appYield != null && session.currentRound == null

    /**
     * The recording did not open, or Android silenced it, while another app records (roadmap D272, D278). When the watcher
     * already saw that app stop, the debounce starts at once, so the session tries again instead of waiting for a change
     * that already happened. ASR thread.
     * zh-CN: 有其他应用在录音时录音打不开或被 Android 静音 (路线图 D272, D278). 观察者已看到那个应用停止时立即开始防抖计时, 会话会再试, 而不是等待
     * 已经发生过的变化. ASR 线程.
     */
    override fun yieldToApp() {
        val yielding = appYield ?: return
        stopMicrophone()
        applyYield(yielding.observe(true, SystemClock.elapsedRealtime()))
        if (!runtime.foreignRecordings.watchedActive) foreignRecording(false)
    }

    /** Any thread: the session may end on a binder thread. zh-CN: 任意线程: 会话可能在 Binder 线程上结束. */
    override fun onMicrophoneFreed() {
        lift?.cancel(false)
        lift = null
        synchronized(watchLock) {
            unwatched = true
            if (!watching) return
            watching = false
            runtime.foreignRecordings.unsubscribe(foreignListener)
        }
    }

    /**
     * Roadmap D229: a `thenListen` round of a background session is a dictation, so it holds the microphone of the table
     * from its hit to its end; one that cannot get it (the microphone went to another session meanwhile) is cancelled.
     * ASR thread. zh-CN: 路线图 D229: 后台会话的 `thenListen` 轮次是听写, 从命中到结束占用会话表的麦克风; 拿不到 (麦克风已给了其他会话) 的轮次被取消.
     * ASR 线程.
     */
    private fun syncRound() {
        if (!slot.background) return
        val inRound = session.currentRound != null && !session.isEnded
        if (inRound == rounding) return
        if (!inRound) {
            rounding = false
            runtime.sessions.endRound(slot)
            return
        }
        if (runtime.sessions.startRound(slot)) {
            rounding = true
            Log.i(TAG, "Wake session ${session.id}: the thenListen round holds the microphone")
        } else {
            Log.w(TAG, "Wake session ${session.id}: the microphone is in use; the thenListen round is cancelled")
            session.finishRound(discard = true)
        }
    }

    override fun accept(samples: FloatArray) {
        // Before the spotter, so a hit finds its own audio in the tail (roadmap D139).
        tail?.write(samples)
        session.accept(samples)
        syncRound()
        retryYield()
        val current = gate ?: return
        // Every 5 minutes of audio: how much of it the spotter decoded, for the device runs (roadmap P8.1).
        if (current.heard - gateLogged >= GATE_LOG_SAMPLES) {
            gateLogged = current.heard
            Log.i(TAG, "Voice gate of ${session.id}: ${AudioInput.millis(current.passed) / 1000} s of ${AudioInput.millis(current.heard) / 1000} s decoded, ${current.openings} openings")
        }
    }

    override fun stopSession(discard: Boolean) = if (discard) session.cancel() else session.finish()

    override fun failSession(code: String, message: String) = session.fail(code, message)

    override fun warn(code: String, message: String) = session.warning(code, message)

    override fun feed(pcm16: ByteArray?): Unit =
        throw SpeechBundles.thrown(SpeechErrorCodes.INVALID_OPTIONS, "feed() is for sessions opened with source \"external\"")

    private companion object {
        val GATE_LOG_SAMPLES = AudioInput.samples(300_000)
    }

    override fun snapshot(): Bundle = SpeechBundles.snapshot(session.id, session.state.wire, session.modelId, session.text)

    override fun finishRound(discard: Boolean) = onAsr {
        session.finishRound(discard)
        syncRound()
        retryYield()
        if (session.isEnded) cleanup()
    }
}
