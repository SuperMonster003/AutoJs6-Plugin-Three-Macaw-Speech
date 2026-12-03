package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechErrorCodes

/**
 * What a microphone session does when its recording fails to open or Android silences it (roadmap P15.4.2, D272, D278).
 * Pure: the caller tells whether another app records right now ([decide]'s `foreign`), which contract version the
 * session was opened with and whether the session yields to other apps. Without another app's recording the session
 * keeps the codes of 1.6.x (`ENGINE_FAILED` for an open failure, `PERMISSION_DENIED` for silencing); with one, a
 * session that yields pauses instead (hold reason `app`), a version 3 session hears `MICROPHONE_BUSY` and an older
 * one keeps its old code with a message that names the other app.
 * zh-CN: 麦克风会话的录音打不开或被 Android 静音时怎么办 (路线图 P15.4.2, D272, D278). 纯函数: 调用方告知此刻是否有别的应用在录音 ([decide] 的
 * `foreign`), 会话打开时的契约版本, 以及会话是否让出给别的应用. 没有别的应用录音时沿用 1.6.x 的错误码 (打不开为 `ENGINE_FAILED`, 被静音为
 * `PERMISSION_DENIED`); 有时, 会让出的会话改为暂停 (保持原因 `app`), 契约版本 3 的会话收到 `MICROPHONE_BUSY`, 更早的版本保留原错误码, 但消息里写明
 * 是别的应用在录音.
 */
object MicrophoneTrouble {

    enum class Problem { OPEN_FAILED, SILENCED }

    /** [ERROR] ends the session, [WARNING] keeps it, [YIELD] pauses it until the other app stops. zh-CN: [ERROR] 结束会话, [WARNING] 保留会话, [YIELD] 暂停到别的应用停止. */
    enum class Action { YIELD, ERROR, WARNING }

    data class Verdict(val action: Action, val code: String, val message: String)

    const val OPEN_FAILED_MESSAGE = "Another app is recording, so the microphone of 3-Macaw Speech did not open (Android 9 and earlier let one app record at a time)"
    const val SILENCED_MESSAGE = "Another app is recording; Android gives it the microphone and silences 3-Macaw Speech until it stops"

    /**
     * [code] and [message] are what the session would report without another app: the open failure's code (usually
     * `ENGINE_FAILED`) or the silencing warning (`PERMISSION_DENIED`).
     * zh-CN: [code] 与 [message] 是没有别的应用时会话本来报告的内容: 打开失败的错误码 (通常是 `ENGINE_FAILED`) 或静音警告 (`PERMISSION_DENIED`).
     */
    fun decide(problem: Problem, foreign: Boolean, callVersion: Int, canYield: Boolean, code: String, message: String): Verdict {
        val action = if (problem == Problem.OPEN_FAILED) Action.ERROR else Action.WARNING
        if (!foreign) return Verdict(action, code, message)
        val busy = if (problem == Problem.OPEN_FAILED) OPEN_FAILED_MESSAGE else SILENCED_MESSAGE
        if (canYield) return Verdict(Action.YIELD, SpeechErrorCodes.MICROPHONE_BUSY, busy)
        return if (callVersion >= SpeechContract.CALL_VERSION_3) Verdict(action, SpeechErrorCodes.MICROPHONE_BUSY, busy) else Verdict(action, code, busy)
    }
}
