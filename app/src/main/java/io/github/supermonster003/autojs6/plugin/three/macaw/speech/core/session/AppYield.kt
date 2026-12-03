package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

/**
 * Yielding the microphone to other apps (roadmap P15.4.4, D276, D278), for one wake session that yields: another app's
 * recording appears -> [Step.HOLD] at once (hold reason `app`); every other app's recording is gone -> [Step.LIFT]
 * after [quietMillis] without a new one (the debounce: an input method that stops and starts again within a moment
 * does not make the session record in between). A session that cannot hold now (a `thenListen` round runs, which is a
 * dictation and never yields) holds once the caller says it can ([retry]). Pure, one thread (the ASR thread).
 * zh-CN: 把麦克风让给其他应用 (路线图 P15.4.4, D276, D278), 每个会让出的唤醒会话一份: 其他应用的录音出现 -> 立即 [Step.HOLD] (保持原因 `app`);
 * 其他应用的录音全部消失 -> 在 [quietMillis] 内没有新的录音后 [Step.LIFT] (防抖: 输入法停下又马上开始时, 会话不在中间录音). 此刻不能保持的会话
 * (正在进行 `thenListen` 轮次, 即从不让出的听写) 在调用方告知可以时再保持 ([retry]). 纯函数, 单线程 (ASR 线程).
 */
class AppYield(private val quietMillis: Long = QUIET_MILLIS) {

    enum class Step { NONE, HOLD, LIFT }

    /** The session yields to another app now. zh-CN: 会话此刻正让给其他应用. */
    var held = false
        private set

    /** Another app records, as last observed. zh-CN: 最近一次观察到其他应用在录音. */
    var foreign = false
        private set

    private var goneAt = NONE

    /**
     * Another app's recording appeared ([active]) or every one went away, at [now] (milliseconds of a monotonic clock).
     * zh-CN: 在 [now] (单调时钟毫秒) 时其他应用的录音出现 ([active]) 或全部消失.
     */
    fun observe(active: Boolean, now: Long, canHold: Boolean = true): Step {
        foreign = active
        if (active) {
            goneAt = NONE
            if (held || !canHold) return Step.NONE
            held = true
            return Step.HOLD
        }
        if (held && goneAt == NONE) goneAt = now
        return Step.NONE
    }

    /** The session can hold again (its round ended): holds if another app still records. zh-CN: 会话又可以保持了 (轮次已结束): 其他应用仍在录音时保持. */
    fun retry(now: Long): Step = observe(foreign, now)

    /** When [due] lifts the hold, or null when no lift is pending. zh-CN: [due] 解除保持的时刻; 没有待解除的保持时为 null. */
    fun liftAt(): Long? = if (held && !foreign && goneAt != NONE) goneAt + quietMillis else null

    fun due(now: Long): Step {
        val at = liftAt() ?: return Step.NONE
        if (now < at) return Step.NONE
        held = false
        goneAt = NONE
        return Step.LIFT
    }

    companion object {
        /** The debounce of roadmap D278. zh-CN: 路线图 D278 的防抖时长. */
        const val QUIET_MILLIS = 2000L
        private const val NONE = Long.MIN_VALUE
    }
}
