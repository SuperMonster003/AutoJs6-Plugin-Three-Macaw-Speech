package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.MicrophoneTrouble.Action
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.MicrophoneTrouble.Problem
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The decision table of roadmap P15.4.2 (D272, D278): the problem (open failure, silencing), whether another app
 * records, the contract version of the call and whether the session yields, against the action, code and message.
 * zh-CN: 路线图 P15.4.2 的决策表 (D272, D278): 问题 (打不开, 被静音), 是否有别的应用在录音, 调用的契约版本, 会话是否让出, 对应的动作, 错误码与消息.
 */
class MicrophoneTroubleTest {

    private val v1 = SpeechContract.CALL_VERSION_1
    private val v3 = SpeechContract.CALL_VERSION_3
    private val engine = SpeechErrorCodes.ENGINE_FAILED
    private val denied = SpeechErrorCodes.PERMISSION_DENIED
    private val busy = SpeechErrorCodes.MICROPHONE_BUSY

    private fun row(problem: Problem, foreign: Boolean, version: Int, canYield: Boolean, action: Action, code: String, message: String) {
        val original = if (problem == Problem.OPEN_FAILED) "AudioRecord did not initialize" else "Android silences the microphone"
        val verdict = MicrophoneTrouble.decide(problem, foreign, version, canYield, if (problem == Problem.OPEN_FAILED) engine else denied, original)
        val expectedMessage = message.ifEmpty { original }
        assertEquals("$problem foreign=$foreign v$version yield=$canYield", MicrophoneTrouble.Verdict(action, code, expectedMessage), verdict)
    }

    @Test
    fun `without another app the codes of 1_6 stay`() {
        for (version in listOf(v1, v3)) {
            for (canYield in listOf(false, true)) {
                row(Problem.OPEN_FAILED, false, version, canYield, Action.ERROR, engine, "")
                row(Problem.SILENCED, false, version, canYield, Action.WARNING, denied, "")
            }
        }
    }

    @Test
    fun `version 3 sessions hear MICROPHONE_BUSY while another app records`() {
        row(Problem.OPEN_FAILED, true, v3, false, Action.ERROR, busy, MicrophoneTrouble.OPEN_FAILED_MESSAGE)
        row(Problem.SILENCED, true, v3, false, Action.WARNING, busy, MicrophoneTrouble.SILENCED_MESSAGE)
    }

    @Test
    fun `older calls keep their code but the message names the other app`() {
        row(Problem.OPEN_FAILED, true, v1, false, Action.ERROR, engine, MicrophoneTrouble.OPEN_FAILED_MESSAGE)
        row(Problem.SILENCED, true, v1, false, Action.WARNING, denied, MicrophoneTrouble.SILENCED_MESSAGE)
        row(Problem.SILENCED, true, SpeechContract.CALL_VERSION_2, false, Action.WARNING, denied, MicrophoneTrouble.SILENCED_MESSAGE)
    }

    @Test
    fun `a yielding session pauses instead of failing whatever the version`() {
        for (version in listOf(v1, v3)) {
            row(Problem.OPEN_FAILED, true, version, true, Action.YIELD, busy, MicrophoneTrouble.OPEN_FAILED_MESSAGE)
            row(Problem.SILENCED, true, version, true, Action.YIELD, busy, MicrophoneTrouble.SILENCED_MESSAGE)
        }
    }
}
