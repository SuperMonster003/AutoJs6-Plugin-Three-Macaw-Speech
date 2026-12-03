package io.github.supermonster003.autojs6.plugin.three.macaw.speech

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.AssistantDevice.capture
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.AssistantDevice.exists
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.AssistantDevice.text
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.SpeechException
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioInput
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.MicrophoneSource
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.runtime.SherpaEngines
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.Keyword
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.KeywordStream
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.VoiceGatedKeywords
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.data.SpeechPreferences
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ListeningDuration
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentAction
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentNotifications
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentPause
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentPower
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentRule
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentPreferences
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentSettings
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentStartActivity
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentWake
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident.ResidentWakeService
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.service.SpeechModels
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.service.SpeechRuntime
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.trigger.TriggerPreferences
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.trigger.TriggerResumeReceiver
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.assistant.AssistantActivity
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.settings.SettingsActivity
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechOptionKeys
import org.autojs.plugin.speech.api.SpeechResultKeys
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.log10

/**
 * The resident wake word on a device (roadmap P7.4 E3, opt-in `-e macawResident true`): the settings switch starts the
 * microphone foreground service; the keyword of `kws-zh-6.wav` (the stored wake word for the run) opens the sheet or posts
 * "Tap to speak" (D71, D79); every other microphone session silences it until it ends (D72, D76); the listening time turns
 * the switch off (D77); "only while charging" pauses and resumes with `dumpsys battery` (D77, D76); another resident
 * listener turns it away (D75); a reboot reminds and the trampoline resumes (D74); with `-e macawKeyguard true` a hit
 * turns the screen on (D73). The sound comes from the [VirtualRoom] (`-e macawRoom virtual`) or the speaker. Roadmap
 * P8.1: `-e macawPower` picks a power saving variant, `-e macawHitRate` and `-e macawGateRecordings` add the hit counts and
 * the voice gate comparison. Roadmap P15.4 (`-e macawContention true`): a script's pause and the yield to another app (the
 * test APK's rival, or the voice key of a real input method, see [RealRecorder]). The stored settings, the switch and the
 * notification question are restored afterwards; nothing on the screen is tapped outside the plugin's own screens, except
 * the voice key that `-e macawRealTap` names.
 * zh-CN: 设备上的常驻唤醒 (路线图 P7.4 E3, 需显式开启 `-e macawResident true`): 设置开关启动麦克风前台服务; `kws-zh-6.wav` 中的关键词 (本次运行保存的
 * 唤醒词) 打开弹层或发出 "点此说话" (D71, D79); 其他麦克风会话让它静默直到结束 (D72, D76); 监听时长到点关闭开关 (D77); "只在充电时监听" 随
 * `dumpsys battery` 暂停与恢复 (D77, D76); 其他常驻监听让它关闭 (D75); 重启后提醒, 跳板恢复 (D74); 有 `-e macawKeyguard true` 时命中点亮屏幕 (D73).
 * 声音来自 [VirtualRoom] (`-e macawRoom virtual`) 或扬声器. 路线图 P8.1: `-e macawPower` 选择省电做法, `-e macawHitRate` 与 `-e macawGateRecordings`
 * 另外统计命中数与比较语音门. 路线图 P15.4 (`-e macawContention true`): 脚本的暂停与让出给别的应用 (测试 APK 的录音应用, 或真实输入法的语音键, 见
 * [RealRecorder]). 之后恢复保存的设置, 开关与通知询问标记; 只点按插件自己的界面, 以及 `-e macawRealTap` 指定的语音键.
 */
@RunWith(AndroidJUnit4::class)
class ResidentWakeDeviceTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val preferences = ResidentPreferences(context)
    private val sessions get() = SpeechRuntime.get(context).sessions
    private val prefix: String get() = SpeechDevice.argument("macawPrefix") ?: "resident"

    /** `-e macawStove true`: 3-Stove Agent's resident listener is on (the run script switched its component on). zh-CN: 3-Stove Agent 的常驻监听已开启. */
    private val stove: Boolean get() = SpeechDevice.argument("macawStove") == "true"

    /** The route the run expects (`open` or `notify`, D71), any when absent. zh-CN: 本次运行预期的路线, 缺省时不限. */
    private val expectedRoute: String? get() = SpeechDevice.argument("macawRoute")

    /**
     * `-e macawPower off|gate|vad|step|both`: a measured variant of roadmap P8.1.1; absent, the stored power saving switch
     * (on by default, D123) decides. zh-CN: 路线图 P8.1.1 实测的做法; 缺省时由保存的省电模式开关决定 (默认开, D123).
     */
    private val power: String get() = SpeechDevice.argument("macawPower") ?: "setting"
    private lateinit var saved: ResidentSettings
    private var savedOn = false
    private var savedAsked = false

    @Before
    fun prerequisites() {
        assumeTrue("opt-in: -e macawResident true", SpeechDevice.argument("macawResident") == "true")
        assumeTrue("RECORD_AUDIO is granted", context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        assumeTrue("the wake word model is installed", SpeechDevice.installed(SpeechDevice.KWS))
        assumeTrue("a recognition model is installed", SpeechModels.get(context).list(kind = SpeechContract.KIND_ASR, installed = true).isNotEmpty())
        rival(false)
        if (!stove) assumeTrue("no other resident listener is on", ResidentWake.others(context).isEmpty())
        saved = preferences.read()
        savedOn = ResidentWake.enabled(context)
        ResidentWake.turnOff(context)
        awaitStopped()
        // The switch asks for the notification permission once (D78): never a system dialog during the run.
        val speech = SpeechPreferences(context)
        savedAsked = speech.notificationsAsked
        speech.notificationsAsked = true
        // Roadmap P11.3.5 (D188): `-e macawKeywords <n>` listens for n words (up to 10), the keyword of the recording first.
        val count = SpeechDevice.argument("macawKeywords")?.toIntOrNull()?.coerceIn(1, OTHER_KEYWORDS.size + 1) ?: 1
        val rules = (listOf(KEYWORD) + OTHER_KEYWORDS.take(count - 1)).map { ResidentRule(it) }
        preferences.write(ResidentSettings(rules = rules, readAloud = true, powerSaving = SpeechDevice.argument("macawPowerSaving") != "false"))
        ResidentWake.powerOverride = ResidentPower.variant(power)
        AssistantDevice.setUpRoom()
    }

    @After
    fun cleanUp() {
        if (!::saved.isInitialized) return
        ResidentPause.clear()
        closeSheets()
        ResidentWake.turnOff(context)
        awaitStopped()
        ResidentWake.powerOverride = null
        rival(false)
        AssistantDevice.shell("dumpsys battery reset")
        AssistantDevice.tearDownRoom()
        SpeechPreferences(context).notificationsAsked = savedAsked
        preferences.write(saved)
        // The switch was on before the run: it stays enabled and resumes at the next visible screen (D74).
        if (savedOn) ResidentWake.setEnabled(context, true)
        notifications().forEach { if (it.id != ResidentNotifications.LISTENING_ID) manager().cancel(it.id) }
    }

    // Helpers ---------------------------------------------------------------------------------------------------------

    private fun manager(): NotificationManager = context.getSystemService(NotificationManager::class.java)

    private fun notifications() = manager().activeNotifications.filter { it.id in RESIDENT_IDS }

    private fun posted(id: Int): Boolean = manager().activeNotifications.any { it.id == id }

    private fun state(): ResidentNotifications.State? {
        var value: ResidentNotifications.State? = null
        instrumentation.runOnMainSync { value = ResidentWakeService.runningState }
        return value
    }

    private fun running(): Boolean {
        var value = false
        instrumentation.runOnMainSync { value = ResidentWakeService.running != null }
        return value
    }

    private fun await(millis: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(100)
        }
        return condition()
    }

    private fun awaitState(wanted: ResidentNotifications.State, millis: Long = 60_000): Boolean = await(millis) { state() == wanted }

    private fun awaitStopped(): Boolean = await(15_000) { !running() }

    /**
     * Turns the test APK's rival listener on or off through its switch, which runs in the test APK's own process (shell may
     * only change the components of a test-only package). zh-CN: 经测试 APK 自己进程中的开关启用或禁用对方 (shell 只能修改 test-only 包的组件).
     */
    private fun rival(on: Boolean) {
        context.sendBroadcast(
            Intent().setComponent(ComponentName(TEST_PACKAGE, RivalResidentListener.Switch::class.java.name))
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES).putExtra(RivalResidentListener.EXTRA_ENABLED, on),
        )
        await(15_000) { ResidentWake.others(context).any { it.packageName == TEST_PACKAGE } == on }
    }

    /** Runs [block] with the settings screen on top, the visible state the service starts from. zh-CN: 在设置页位于顶层时运行. */
    private fun <T> withSettings(block: (SettingsActivity) -> T): T = ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
        var result: Result<T>? = null
        scenario.onActivity { activity -> result = runCatching { block(activity) } }
        result!!.getOrThrow()
    }

    private fun turnOn() {
        withSettings { activity -> assertTrue("the service starts", ResidentWake.turnOn(activity)) }
        assertTrue("the wake session is ready, state=${state()}", awaitState(ResidentNotifications.State.WAITING))
    }

    private fun closeSheets() {
        AssistantDevice.resumed().filterIsInstance<AssistantActivity>().forEach { activity -> activity.runOnUiThread { activity.finish() } }
        AssistantDevice.awaitGone(AssistantActivity::class.java.name)
    }

    /**
     * Plays the keyword until the resident service counts one more hit, at most [MAX_PLAYS] times (a play may miss, see
     * TakeoverDeviceTest); answers the plays, or 0 when it was never heard.
     * zh-CN: 播放关键词直到常驻服务多计一次命中, 至多 [MAX_PLAYS] 次; 返回播放次数, 一直没听到时为 0.
     */
    private fun hit(): Int {
        val before = ResidentWakeService.hits
        for (play in 1..MAX_PLAYS) {
            AssistantDevice.play(KEYWORD_AUDIO)
            if (await(HIT_WAIT_MILLIS) { ResidentWakeService.hits > before }) return play
        }
        return 0
    }

    /** The sheet opened (OPEN) or "Tap to speak" was posted (NOTIFY); answers which. zh-CN: 弹层已打开或已发 "点此说话"; 返回哪一种. */
    private fun route(): String {
        assertTrue("the sheet opens or Tap to speak is posted", await(15_000) { sheetShown() || posted(ResidentNotifications.SPEAK_ID) })
        return if (sheetShown()) "open" else "notify"
    }

    private fun sheetShown(): Boolean = AssistantDevice.resumed().any { it is AssistantActivity }

    /** Clicks the switch row once it is enabled (the availability check runs off the main thread). zh-CN: 开关行可用后点按. */
    private fun clickSwitch() {
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasTestTag("macaw.settings.resident")).fetchSemanticsNodes().any { it.config.getOrNull(SemanticsProperties.Disabled) == null }
        }
        compose.onNodeWithTag("macaw.settings.resident", useUnmergedTree = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    }

    // Tests -----------------------------------------------------------------------------------------------------------

    @Test
    fun theSwitchListensAndTheWakeWordOpensTheSheet() {
        // D78 through the settings screen: the row waits for the availability check, then the switch turns on.
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use {
            clickSwitch()
            // D71: asked only when nothing else may open the sheet from the background; "Not now" still turns it on.
            if (await(3_000) { compose.exists("macaw.dialog.residentOverlay") }) {
                Thread.sleep(DIALOG_SETTLE_MILLIS)
                capture(prefix, "overlay")
                compose.onNodeWithTag("macaw.dialog.residentOverlay.cancel").performSemanticsAction(SemanticsActions.OnClick)
            }
            assertTrue("the wake session is ready, state=${state()}", awaitState(ResidentNotifications.State.WAITING))
            assertTrue(ResidentWake.enabled(context))
            assertTrue("D75: the ongoing notification", posted(ResidentNotifications.LISTENING_ID))
            assertTrue("D76: the background holder records", sessions.backgroundListening)
            assertFalse("it never counts as the microphone holder", sessions.microphoneInUse)
            capture(prefix, "settings-on")
        }
        val plays = hit()
        assertTrue("the wake word is heard", plays > 0)
        val route = route()
        expectedRoute?.let { assertEquals("D71: the route of this run", it, route) }
        var tapped = false
        if (route == "notify") {
            // D71: "Tap to speak" opens the sheet; the tap cancels it.
            val speak = manager().activeNotifications.first { it.id == ResidentNotifications.SPEAK_ID }
            speak.notification.contentIntent.send()
            tapped = await(15_000) { sheetShown() }
            capture(prefix, "speak-tapped")
            closeSheets()
            manager().cancel(ResidentNotifications.SPEAK_ID)
        }
        var silenced = false
        if (route == "open") {
            // The sheet dictates: the resident word steps aside (D76), and reads the result aloud (D69).
            silenced = await(15_000) { !sessions.backgroundListening }
            AssistantDevice.play("test-audio/en.wav")
            compose.waitUntil(30_000) { compose.exists("macaw.assistant.text") || compose.exists("macaw.assistant.noMatch") }
            capture(prefix, "sheet")
            Thread.sleep(READ_ALOUD_MILLIS)
            closeSheets()
        }
        val resumed = await(15_000) { sessions.backgroundListening }
        val again = hit()
        if (route == "open") closeSheets()
        SpeechDevice.log("resident switch on, hit route=$route plays=$plays tapped=$tapped silencedBySheet=$silenced resumed=$resumed again=$again")
        if (route == "notify") assertTrue("Tap to speak opens the sheet", tapped)
        assertTrue("listening again after the sheet", resumed)
        assertTrue("the wake word is heard again", again > 0)
        if (route == "open") assertTrue("the sheet silenced the resident word", silenced)
    }

    /**
     * Roadmap P8.1.1 / P8.1.4 (opt-in `-e macawHitRate <plays>`): the keyword played that many times at full and at a
     * quarter of the level (about -12 dB, the soft wake word the power saving mode may miss), [RATE_PAUSE_MILLIS] apart;
     * counts the plays the resident service heard within [HIT_WAIT_MILLIS] of their end, and those it heard later
     * (within [LATE_WAIT_MILLIS] more). Only the numbers are asserted elsewhere (the run script compares them).
     * zh-CN: 路线图 P8.1.1 / P8.1.4 (需显式开启 `-e macawHitRate <次数>`): 以原音量与四分之一音量 (约 -12 dB, 省电模式可能漏掉的轻声唤醒词) 各播放关键词
     * 若干次, 间隔 [RATE_PAUSE_MILLIS]; 统计播放结束后 [HIT_WAIT_MILLIS] 内常驻服务听到的次数, 以及更晚 (再过 [LATE_WAIT_MILLIS] 以内) 听到的次数.
     * 只记录数字 (由运行脚本比较).
     */
    @Test
    fun theWakeWordIsCountedAtTwoLevels() {
        val plays = SpeechDevice.argument("macawHitRate")?.toIntOrNull()
        assumeTrue("opt-in: -e macawHitRate <plays>", plays != null && plays > 0)
        turnOn()
        // Heard within HIT_WAIT_MILLIS of the end of the play, and heard later (within LATE_WAIT_MILLIS more).
        fun count(gain: Float): Pair<Int, Int> {
            var heard = 0
            var late = 0
            repeat(plays!!) {
                val before = ResidentWakeService.hits
                AssistantDevice.play(KEYWORD_AUDIO, tail = 0, gain = gain)
                when {
                    await(HIT_WAIT_MILLIS) { ResidentWakeService.hits > before } -> heard++
                    await(LATE_WAIT_MILLIS) { ResidentWakeService.hits > before } -> late++
                }
                closeSheets()
                manager().cancel(ResidentNotifications.SPEAK_ID)
                // The sheet a hit opened silenced the resident word; it listens again before the next play.
                await(15_000) { sessions.backgroundListening }
                Thread.sleep(RATE_PAUSE_MILLIS)
            }
            return heard to late
        }
        val (full, fullLate) = count(1f)
        val (quarter, quarterLate) = count(0.25f)
        SpeechDevice.log("resident hit rate power=$power full=$full/$plays quarter=$quarter/$plays late=$fullLate/$quarterLate")
        assertTrue("the wake word is heard at the full level", full > 0)
    }

    /**
     * Roadmap P8.1.1 (opt-in `-e macawGateRecordings <plays>`): records the room and the keyword played through the speaker
     * that many times at the full and at a quarter of the level, plus [ROOM_MILLIS] of the room alone, then spots each
     * recording with the plain stream and with voice gate settings (the defaults, with the silero VAD as well, the VAD
     * alone, other rises). Per recording: the levels, the plain hits and per setting `hits@onset/openings x decoded s` (onset in ms
     * from the play's start). Only numbers are logged.
     * zh-CN: 路线图 P8.1.1 (需显式开启 `-e macawGateRecordings <次数>`): 录下房间声, 以及经扬声器以原音量与四分之一音量各播放若干次的关键词, 外加
     * [ROOM_MILLIS] 的纯房间声; 然后对每段录音分别用普通流与几种语音门设置检测 (默认值, 另加 silero VAD, 只用 VAD, 其他上升阈值). 每段输出电平, 普通流的
     * 命中数, 以及每种设置的 `命中数@开门时刻/开门次数 x 解码秒数` (开门时刻为相对播放开始的毫秒数). 只记录数字.
     */
    @Test
    fun theVoiceGateIsComparedOnRecordings() {
        val plays = SpeechDevice.argument("macawGateRecordings")?.toIntOrNull()
        assumeTrue("opt-in: -e macawGateRecordings <plays>", plays != null && plays > 0)
        val runtime = SpeechRuntime.get(context)
        val model = runtime.resolve(SpeechContract.KIND_KWS, SpeechDevice.KWS)
        val buffer = runtime.keywordBuffer(model, listOf(Keyword(KEYWORD)))
        // Gain 0: the room alone.
        val recordings = (List(plays!!) { 1f } + List(plays) { 0.25f } + 0f).map { gain -> gain to record(gain) }
        // Setting name to (with the silero VAD, rise dB): a rise of 0 leaves the VAD alone.
        val settings = listOf(
            "gate" to (false to VoiceGatedKeywords.RISE_DB),
            "vad" to (true to VoiceGatedKeywords.RISE_DB),
            "vadOnly" to (true to 0f),
            "rise6" to (false to 6f),
            "rise12" to (false to 12f),
        )
        runtime.acquireKeywords(model).use { lease ->
            val engine = lease.engine
            recordings.forEach { (gain, recording) ->
                val (samples, start) = recording
                val plain = spot(engine.stream(buffer, 1), samples, start)
                val gated = settings.map { (name, setting) ->
                    val vad = if (setting.first) SherpaEngines.vad(context.assets, SpeechRuntime.SESSION_VAD) else null
                    val gate = VoiceGatedKeywords(engine.stream(buffer, 1), vad, riseDb = setting.second)
                    val (hits, onset) = spot(gate, samples, start)
                    "$name=$hits@${onset ?: "-"}/${gate.openings}x${AudioInput.millis(gate.passed) / 100 / 10.0}s"
                }
                SpeechDevice.log("gate recording gain=$gain total=${AudioInput.millis(samples.size.toLong())}ms room=${level(samples, 0, start)}dB " +
                    "play=${level(samples, start, start + AudioInput.samples(2_000).toInt())}dB plain=${plain.first} ${gated.joinToString(" ")}")
            }
        }
    }

    /** 2 s of the room, then the keyword at [gain] (or [ROOM_MILLIS] of the room at 0); answers the samples and the play's start. */
    private fun record(gain: Float): Pair<FloatArray, Int> {
        val audio = Collections.synchronizedList(ArrayList<FloatArray>())
        val microphone = MicrophoneSource(object : MicrophoneSource.Listener {
            override fun onAudio(samples: FloatArray) {
                audio += samples
            }

            override fun onSilenced(silenced: Boolean) = Unit
            override fun onFailure(error: SpeechException) = Unit
        })
        microphone.start()
        Thread.sleep(2_000)
        val start = synchronized(audio) { audio.sumOf { it.size } }
        if (gain == 0f) Thread.sleep(ROOM_MILLIS) else AssistantDevice.play(KEYWORD_AUDIO, tail = 2_000, gain = gain)
        microphone.stop()
        return synchronized(audio) { audio.flatMap { it.asList() }.toFloatArray() } to start
    }

    /** Hits of [stream] on [samples] in 20 ms steps, then 2 s of silence; and the first time it was open (ms from [start]). */
    private fun spot(stream: KeywordStream, samples: FloatArray, start: Int): Pair<Int, Long?> {
        var hits = 0
        var onset: Long? = null
        stream.use {
            val step = MicrophoneSource.FRAME_SAMPLES
            for (offset in samples.indices step step) {
                it.accept(samples.copyOfRange(offset, minOf(samples.size, offset + step)))
                if (onset == null && (it as? VoiceGatedKeywords)?.open == true) onset = AudioInput.millis((offset - start).toLong())
                if (it.poll() != null) hits++
            }
            repeat(100) { _ ->
                it.accept(FloatArray(step))
                if (it.poll() != null) hits++
            }
        }
        return hits to onset
    }

    /** The RMS level of samples[from, to) in dBFS, one decimal. zh-CN: 该段采样的 RMS 电平 (dBFS). */
    private fun level(samples: FloatArray, from: Int, to: Int): String {
        val part = samples.copyOfRange(from.coerceIn(0, samples.size), to.coerceIn(0, samples.size))
        val power = part.sumOf { (it * it).toDouble() } / maxOf(1, part.size)
        return "%.1f".format(Locale.ROOT, 10 * log10(maxOf(power, 1e-12)))
    }

    @Test
    fun everyOtherMicrophoneSessionSilencesItUntilItEnds() {
        turnOn()
        val before = ResidentWakeService.hits
        // D72: a script's wake session (a test client) records instead, and hears the keyword itself.
        val clientHits = AssistantDevice.Wake(KEYWORD).use { wake ->
            assertTrue("silenced by the client's wake session", await(5_000) { !sessions.backgroundListening })
            var plays = 0
            while (plays < MAX_PLAYS && wake.hits.isEmpty()) {
                AssistantDevice.play(KEYWORD_AUDIO)
                plays++
                await(HIT_WAIT_MILLIS) { wake.hits.isNotEmpty() }
            }
            wake.hits.size
        }
        val resident = ResidentWakeService.hits - before
        assertTrue("listening again after the client", await(10_000) { sessions.backgroundListening })
        // A script dictation is never refused because of the resident word (no SESSION_BUSY).
        val ended = CountDownLatch(1)
        val dictation = AssistantDevice.dictation(ended)
        val silenced = await(5_000) { !sessions.backgroundListening }
        dictation.cancel()
        assertTrue(ended.await(15, TimeUnit.SECONDS))
        val resumed = await(10_000) { sessions.backgroundListening }
        SpeechDevice.log("resident yields client hits=$clientHits resident hits meanwhile=$resident dictation silenced=$silenced resumed=$resumed")
        assertTrue("the client hears the keyword", clientHits > 0)
        assertEquals("the resident word stays silent meanwhile", 0, resident)
        assertTrue(silenced)
        assertTrue(resumed)
        assertEquals("still waiting", ResidentNotifications.State.WAITING, state())
    }

    @Test
    fun theListeningTimeTurnsTheSwitchOff() {
        preferences.write(preferences.read().copy(duration = ListeningDuration.MINUTES_10))
        turnOn()
        val deadline = preferences.read().deadline
        assertTrue("D77: ten minutes from now", deadline != null && deadline - System.currentTimeMillis() in 9 * 60_000L..10 * 60_000L)
        // The deadline moves forward instead of waiting ten minutes; the running service follows it.
        preferences.update { it.copy(deadline = System.currentTimeMillis() + 3_000) }
        withSettings { activity -> ResidentWake.refresh(activity) }
        val off = await(20_000) { !ResidentWake.enabled(context) && !running() }
        SpeechDevice.log("resident time limit off=$off notifications=${notifications().map { it.id }}")
        assertTrue("the switch turned off at the deadline", off)
        assertTrue("no notification stays, nothing reminds", await(5_000) { notifications().isEmpty() })
        assertTrue("the wake session is closed", await(5_000) { !sessions.backgroundListening })
    }

    @Test
    fun unpluggedItPausesAndPluggedItListensAgain() {
        AssistantDevice.shell("dumpsys battery set ac 1")
        preferences.write(preferences.read().copy(chargingOnly = true))
        turnOn()
        AssistantDevice.shell("dumpsys battery unplug")
        val paused = awaitState(ResidentNotifications.State.PAUSED, 15_000)
        val silent = await(5_000) { !sessions.backgroundListening }
        // Back in the background before the power returns: the session reopens there (D76).
        AssistantDevice.shell("input keyevent KEYCODE_HOME")
        Thread.sleep(2_000)
        AssistantDevice.shell("dumpsys battery set ac 1")
        await(30_000) { state() == ResidentNotifications.State.WAITING || state() == ResidentNotifications.State.BLOCKED }
        Thread.sleep(BLOCK_WAIT_MILLIS)
        val after = state()
        val plays = if (after == ResidentNotifications.State.WAITING) hit() else 0
        if (plays > 0) route()
        closeSheets()
        SpeechDevice.log("resident power paused=$paused silent=$silent plugged state=$after background hit plays=$plays")
        assertTrue("paused while unplugged", paused)
        assertTrue("no recording while paused", silent)
        assertNotEquals("listening or waiting for a tap after the power came back", ResidentNotifications.State.PAUSED, after)
        if (after == ResidentNotifications.State.WAITING) assertTrue("the wake word is heard after the power came back", plays > 0)
    }

    @Test
    fun anotherResidentListenerTurnsTheSwitchAway() {
        rival(true)
        val app = ResidentWake.others(context).singleOrNull()
        assertEquals(TEST_PACKAGE, app?.packageName)
        assertEquals(VoiceCommandTargetTwo::class.java.name, app?.settingsClass)
        // D75 through the settings screen: the conflict dialog names the other app and opens its settings.
        AssistantDevice.Targets().use { targets ->
            ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use {
                clickSwitch()
                compose.waitUntil(15_000) { compose.exists("macaw.dialog.residentConflict") }
                val message = compose.text("macaw.dialog.residentConflict.message").orEmpty()
                Thread.sleep(DIALOG_SETTLE_MILLIS)
                capture(prefix, "conflict")
                compose.onNodeWithTag("macaw.dialog.residentConflict.confirm").performSemanticsAction(SemanticsActions.OnClick)
                val opened = targets.next()?.getString("target")
                val label = app!!.label
                SpeechDevice.log("resident conflict dialog names rival=${label in message} opened=${opened?.substringAfterLast('.')}")
                assertTrue("the dialog names the other app", label in message)
                assertEquals("its settings entry opens", VoiceCommandTargetTwo::class.java.name, opened)
            }
        }
        assertFalse("the switch stays off", ResidentWake.enabled(context))
        // A stale start while the other app listens (D75): the service turns the switch off and says why.
        withSettings { activity -> ResidentWake.turnOn(activity) }
        val away = await(15_000) { !running() && !ResidentWake.enabled(context) }
        SpeechDevice.log("resident conflict at start off=$away stopped notification=${posted(ResidentNotifications.STOPPED_ID)}")
        assertTrue(away)
        assertTrue(posted(ResidentNotifications.STOPPED_ID))
    }

    @Test
    fun theStoveListenerTurnsTheSwitchAway() {
        // E3 with the real 3-Stove Agent (D75): its resident listener is on, so the switch shows the conflict and opens it.
        assumeTrue("opt-in: -e macawStove true", stove)
        val app = ResidentWake.others(context).firstOrNull { it.packageName == STOVE }
        assumeTrue("3-Stove Agent's resident listener is on", app != null)
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use {
            clickSwitch()
            compose.waitUntil(15_000) { compose.exists("macaw.dialog.residentConflict") }
            val message = compose.text("macaw.dialog.residentConflict.message").orEmpty()
            Thread.sleep(DIALOG_SETTLE_MILLIS)
            capture(prefix, "stove-conflict")
            compose.onNodeWithTag("macaw.dialog.residentConflict.confirm").performSemanticsAction(SemanticsActions.OnClick)
            val opened = await(10_000) { AssistantDevice.shell("dumpsys activity activities").lines().any { "ResumedActivity" in it && STOVE in it } }
            capture(prefix, "stove-settings")
            SpeechDevice.log("resident stove conflict names=${app!!.label in message} label=${app.label} settings opened=$opened")
            AssistantDevice.shell("input keyevent KEYCODE_HOME")
            assertTrue("the dialog names 3-Stove Agent", app.label in message)
            assertTrue("3-Stove Agent's resident settings open", opened)
        }
        assertFalse("the switch stays off", ResidentWake.enabled(context))
    }

    @Test
    fun aRebootRemindsAndTheTrampolineResumes() {
        // The receiver would also bring an enabled floating microphone back (D62), which this case must not do.
        assumeTrue("the floating microphone is off", !TriggerPreferences(context).floating)
        turnOn()
        // A reboot or an update ends the process; here the service stops while the switch stays on.
        context.stopService(Intent(context, ResidentWakeService::class.java))
        assertTrue(awaitStopped())
        assertTrue(ResidentWake.enabled(context))
        TriggerResumeReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue("D74: tap to resume", await(5_000) { posted(ResidentNotifications.RESUME_ID) })
        // The notification's tap: the transparent trampoline starts the service while visible.
        context.startActivity(ResidentStartActivity.intent(context))
        val resumed = awaitState(ResidentNotifications.State.WAITING)
        val reminderGone = await(5_000) { !posted(ResidentNotifications.RESUME_ID) }
        // Past the deadline the reminder turns the switch off instead (D77).
        context.stopService(Intent(context, ResidentWakeService::class.java))
        assertTrue(awaitStopped())
        preferences.update { it.copy(duration = ListeningDuration.MINUTES_10, deadline = System.currentTimeMillis() - 1_000) }
        TriggerResumeReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        val off = !ResidentWake.enabled(context) && !posted(ResidentNotifications.RESUME_ID)
        SpeechDevice.log("resident reboot reminder resumed=$resumed reminderGone=$reminderGone expired off=$off")
        assertTrue(resumed)
        assertTrue(reminderGone)
        assertTrue(off)
    }

    @Test
    fun aHitWithTheScreenOffTurnsTheScreenOn() {
        assumeTrue("opt-in: -e macawKeyguard true (emulators)", SpeechDevice.argument("macawKeyguard") == "true")
        preferences.write(preferences.read().copy(readAloud = false))
        turnOn()
        val power = context.getSystemService(PowerManager::class.java)
        AssistantDevice.shell("input keyevent KEYCODE_SLEEP")
        assertTrue("the screen is off", await(10_000) { !power.isInteractive })
        Thread.sleep(2_000)
        val plays = hit()
        val awake = await(15_000) { power.isInteractive }
        val route = if (plays > 0) route() else "none"
        capture(prefix, "screen-off-hit")
        SpeechDevice.log("resident screen off hit plays=$plays route=$route awake=$awake")
        closeSheets()
        AssistantDevice.shell("input keyevent KEYCODE_WAKEUP")
        AssistantDevice.shell("wm dismiss-keyguard")
        assertTrue("D73: heard with the screen off", plays > 0)
        assertEquals("the sheet opens over the lock screen", "open", route)
        assertTrue("the screen turned on", awake)
    }

    // Roadmap P15.4 ---------------------------------------------------------------------------------------------------

    private fun audio(): AudioManager = context.getSystemService(AudioManager::class.java)

    private val contentionRuns: Int get() = SpeechDevice.argument("macawYieldRuns")?.toIntOrNull()?.coerceIn(1, 20) ?: CONTENTION_RUNS

    /**
     * Roadmap P15.4.3 / P15.4.4 (opt-in `-e macawContention true` as well): every wake word only posts "Tap to speak", so a
     * hit opens no sheet that would take the microphone or hide an input method; the test package may record (`pm grant`);
     * the switch "yield the microphone" is on (D279); then the switch turns on.
     * zh-CN: 路线图 P15.4.3 / P15.4.4 (另需 `-e macawContention true`): 每个唤醒词都只发 "点此说话", 命中不会打开占用麦克风或收起输入法的弹层; 测试包
     * 可以录音 (`pm grant`); "让出麦克风" 开关为开 (D279); 然后打开常驻开关.
     */
    private fun contention() {
        assumeTrue("opt-in: -e macawContention true", SpeechDevice.argument("macawContention") == "true")
        AssistantDevice.shell("pm grant $TEST_PACKAGE ${Manifest.permission.RECORD_AUDIO}")
        preferences.update { settings -> settings.copy(rules = settings.rules.map { it.copy(action = ResidentAction.NOTIFY) }, autoYield = true) }
        turnOn()
    }

    private fun listening(): Boolean = state() == ResidentNotifications.State.WAITING && sessions.backgroundListening

    /** [hit], then cancels "Tap to speak" and waits until the wake word listens again. zh-CN: [hit] 后取消 "点此说话" 并等待重新监听. */
    private fun noticeHit(): Int {
        val plays = hit()
        manager().cancel(ResidentNotifications.SPEAK_ID)
        await(15_000) { listening() }
        return plays
    }

    private fun pauseRequest(holder: IBinder, paused: Boolean): Bundle = Bundle().apply {
        putInt(SpeechContract.KEY_CONTRACT_VERSION, SpeechContract.CALL_VERSION_3)
        putBinder(SpeechOptionKeys.HOLDER, holder)
        putBoolean(SpeechOptionKeys.PAUSED, paused)
    }

    /**
     * The resident state every 50 ms with its time, for the checks after a step that blocks the test thread (a voice input
     * of a real app). zh-CN: 每 50 ms 记录一次常驻状态及其时刻, 用于阻塞测试线程的步骤 (真实应用的语音输入) 之后的核对.
     */
    private inner class StateTrail : AutoCloseable {
        private val entries: MutableList<Pair<Long, ResidentNotifications.State?>> = Collections.synchronizedList(ArrayList())

        @Volatile
        private var open = true
        private val poller = thread(name = "MacawStateTrail") {
            while (open) {
                entries += SystemClock.elapsedRealtime() to state()
                SystemClock.sleep(50)
            }
        }

        fun first(wanted: ResidentNotifications.State, from: Long): Long? = synchronized(entries) { entries.firstOrNull { it.first >= from && it.second == wanted }?.first }

        override fun close() {
            open = false
            poller.join(1_000)
        }
    }

    /**
     * Roadmap P15.4.3 (D277): a script's pause stops the resident wake word's recording (gone from the active recording
     * configurations and from `dumpsys audio`) while the switch stays on; another app records sound meanwhile, the wake word
     * is not heard, and the end of that app's recording keeps the script's pause; after the resume it listens and hears the
     * wake word again.
     * zh-CN: 路线图 P15.4.3 (D277): 脚本的暂停停止常驻唤醒的录音 (从活动录音配置与 `dumpsys audio` 中消失), 开关保持开启; 期间对方录到声音, 唤醒词不会
     * 命中, 对方录音结束后脚本的暂停仍然有效; 恢复后重新监听并能命中唤醒词.
     */
    @Test
    fun aScriptPauseFreesTheMicrophone() {
        contention()
        val holder = Binder()
        val uid = context.applicationInfo.uid
        ContentionMonitor(audio()).use { monitor ->
            ContentionRival(context, TEST_PACKAGE, AssistantDevice::shell).use { rival ->
                val ownBefore = await(5_000) { monitor.own().isNotEmpty() }
                val dumpsysBefore = DumpsysRecordings.of(AssistantDevice::shell, uid)
                val pausedAt = SystemClock.elapsedRealtime()
                val answer = SpeechDevice.plugin.setResidentPaused(pauseRequest(holder, true)).getBoolean(SpeechResultKeys.PAUSED)
                val scriptPaused = awaitState(ResidentNotifications.State.SCRIPT_PAUSED, 5_000)
                val ownGone = await(3_000) { monitor.own().isEmpty() }
                val goneMillis = SystemClock.elapsedRealtime() - pausedAt
                val dumpsysPaused = DumpsysRecordings.of(AssistantDevice::shell, uid)
                val stillOn = ResidentWake.enabled(context) && running()
                val result = rival.record(810, RIVAL_MILLIS)
                val heard = rivalHeard(result)
                // Longer than the debounce of the app's yield: its end must not lift the script's pause.
                Thread.sleep(YIELD_SETTLE_MILLIS)
                val stayed = state() == ResidentNotifications.State.SCRIPT_PAUSED && monitor.own().isEmpty()
                val before = ResidentWakeService.hits
                AssistantDevice.play(KEYWORD_AUDIO)
                await(HIT_WAIT_MILLIS) { ResidentWakeService.hits > before }
                val pausedHits = ResidentWakeService.hits - before
                manager().cancel(ResidentNotifications.SPEAK_ID)
                val resumed = !SpeechDevice.plugin.setResidentPaused(pauseRequest(holder, false)).getBoolean(SpeechResultKeys.PAUSED)
                val waiting = await(10_000) { listening() }
                val ownBack = await(3_000) { monitor.own().isNotEmpty() }
                val plays = noticeHit()
                SpeechDevice.log(
                    "resident script pause answer=$answer state=$scriptPaused ownBefore=$ownBefore ownGone=$ownGone in $goneMillis ms " +
                        "dumpsys=${dumpsysBefore.active}->${dumpsysPaused.active} (found=${dumpsysBefore.found}) on=$stillOn rivalHeard=$heard " +
                        "rival=${contentionRivalJson(result, pausedAt)} stayed=$stayed pausedHits=$pausedHits resumed=$resumed waiting=$waiting ownBack=$ownBack plays=$plays",
                )
                assertTrue("D277: the call answers paused", answer)
                assertTrue("the notification shows the script's pause, state=${state()}", scriptPaused)
                assertTrue("the resident wake word recorded before the pause", ownBefore)
                assertTrue("its recording stops", ownGone)
                if (dumpsysBefore.active > 0) assertEquals("dumpsys audio lists no recording of the plugin while paused", 0, dumpsysPaused.active)
                assertTrue("the switch stays on", stillOn)
                assertTrue("the other app records sound meanwhile", heard)
                assertTrue("the end of the other app's recording keeps the script's pause", stayed)
                assertEquals("the wake word is not heard while paused", 0, pausedHits)
                assertTrue("the resume answers not paused", resumed)
                assertTrue("listening again after the resume, state=${state()}", waiting)
                assertTrue("recording again after the resume", ownBack)
                assertTrue("the wake word is heard after the resume", plays > 0)
            }
        }
    }

    /**
     * Roadmap P15.4.4 (D278) with the test APK's rival: `macawYieldRuns` times (5 by default) the resident wake word yields
     * (state YIELDED, its recording gone), the rival records sound, the wake word listens again within 5 s of the rival's
     * end and is heard.
     * zh-CN: 路线图 P15.4.4 (D278), 对方为测试 APK 的录音应用: `macawYieldRuns` 次 (默认 5 次) 常驻唤醒让出 (状态 YIELDED, 录音消失), 对方录到声音,
     * 对方结束后 5 秒内重新监听并能命中唤醒词.
     */
    @Test
    fun theResidentWakeWordYieldsToAnotherApp() {
        contention()
        val lines = ArrayList<String>()
        val problems = ArrayList<String>()
        ContentionMonitor(audio()).use { monitor ->
            ContentionRival(context, TEST_PACKAGE, AssistantDevice::shell).use { rival ->
                repeat(contentionRuns) { index ->
                    if (!await(15_000) { listening() }) problems += "cycle $index: not listening before, state=${state()}"
                    val run = 820 + index
                    rival.start(run, RIVAL_MILLIS)
                    val yielded = await(5_000) { state() == ResidentNotifications.State.YIELDED }
                    val ownGone = await(5_000) { monitor.own().isEmpty() }
                    val result = rival.await(run, RIVAL_MILLIS + 15_000)
                    val stoppedAt = result?.getLong(RivalRecorderActivity.KEY_STOPPED_AT, 0L)?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
                    val back = await(RESUME_LIMIT_MILLIS + 5_000) { listening() }
                    val resumeMillis = if (back) SystemClock.elapsedRealtime() - stoppedAt else -1
                    val heard = rivalHeard(result)
                    val plays = noticeHit()
                    lines += "cycle $index yielded=$yielded ownGone=$ownGone heard=$heard resume=$resumeMillis ms plays=$plays rival=${contentionRivalJson(result, stoppedAt)}"
                    if (!yielded) problems += "cycle $index: no YIELDED state"
                    if (!ownGone) problems += "cycle $index: the plugin kept recording"
                    if (!heard) problems += "cycle $index: the rival recorded no sound"
                    if (resumeMillis !in 0..RESUME_LIMIT_MILLIS) problems += "cycle $index: listening again after $resumeMillis ms"
                    if (plays == 0) problems += "cycle $index: the wake word was not heard after resuming"
                }
            }
        }
        lines.forEach { SpeechDevice.log("resident yield rival $it") }
        SpeechDevice.log("resident yield rival runs=$contentionRuns problems=${problems.size}")
        assertTrue("P15.4.4: $problems", problems.isEmpty())
    }

    /**
     * Roadmap P15.4.4 (D278) with a real app (`-e macawRealAction <action> -e macawRealTap <x>,<y>`, see [RealRecorder]):
     * `macawYieldRuns` voice inputs, each not silenced, the resident wake word yielding within 1.5 s of its start and
     * listening again within 5 s of its end, then hearing the wake word.
     * zh-CN: 路线图 P15.4.4 (D278), 对方为真实应用 (`-e macawRealAction <action> -e macawRealTap <x>,<y>`, 见 [RealRecorder]): `macawYieldRuns` 次
     * 语音输入, 每次都没有被静音, 常驻唤醒在对方开始后 1.5 秒内让出, 结束后 5 秒内重新监听, 然后能命中唤醒词.
     */
    @Test
    fun theResidentWakeWordYieldsToARealApp() {
        val real = RealRecorder.fromArguments(AssistantDevice::shell)
        assumeTrue("pass -e macawRealAction <action> -e macawRealTap <x>,<y>", real != null)
        real!!
        assumeTrue("opt-in: -e macawContention true", SpeechDevice.argument("macawContention") == "true")
        // Before contention(): the resident wake is still off (prerequisites()).
        val warmUp = ContentionMonitor(audio()).use { real.warmUp(it) }
        SpeechDevice.log("resident yield real warm-up ${warmUp.json(warmUp.appearedAt)}")
        contention()
        val lines = ArrayList<String>()
        val problems = ArrayList<String>()
        ContentionMonitor(audio()).use { monitor ->
            StateTrail().use { trail ->
                try {
                    for (index in 0 until contentionRuns) {
                        if (!await(15_000) { listening() }) problems += "cycle $index: not listening before, state=${state()}"
                        val cycle = real.cycle(monitor, REAL_RECORD_MILLIS)
                        val goneAt = cycle.goneAt
                        if (cycle.failure != null || goneAt == null) {
                            problems += "cycle $index: ${cycle.failure}"
                            lines += "cycle $index ${cycle.json(cycle.appearedAt)}"
                            break
                        }
                        val yieldedAt = trail.first(ResidentNotifications.State.YIELDED, cycle.appearedAt - YIELD_GRACE_MILLIS)
                        val yielded = yieldedAt != null && yieldedAt <= cycle.appearedAt + YIELD_GRACE_MILLIS
                        await(RESUME_LIMIT_MILLIS + 5_000) { listening() }
                        val resumeMillis = trail.first(ResidentNotifications.State.WAITING, goneAt)?.let { it - goneAt } ?: -1
                        val plays = noticeHit()
                        lines += "cycle $index yielded=$yielded resume=$resumeMillis ms plays=$plays real=${cycle.json(cycle.appearedAt)}"
                        if (cycle.silenced) problems += "cycle $index: Android silenced the real app"
                        if (!yielded) problems += "cycle $index: no YIELDED state within ${YIELD_GRACE_MILLIS} ms"
                        if (resumeMillis !in 0..RESUME_LIMIT_MILLIS) problems += "cycle $index: listening again after $resumeMillis ms"
                        if (plays == 0) problems += "cycle $index: the wake word was not heard after resuming"
                    }
                } finally {
                    real.leave()
                }
            }
        }
        lines.forEach { SpeechDevice.log("resident yield real $it") }
        SpeechDevice.log("resident yield real runs=$contentionRuns problems=${problems.size}")
        assertTrue("P15.4.4: $problems", problems.isEmpty())
    }

    private companion object {
        /** The keyword of `kws-zh-6.wav` (TakeoverDeviceTest). zh-CN: `kws-zh-6.wav` 中的关键词. */
        const val KEYWORD = "\u6731\u4e3d\u6960"
        const val KEYWORD_AUDIO = "test-audio/kws-zh-6.wav"

        /**
         * The other words of a 10-word run (roadmap P11.3.5, D188): the keywords of KeywordSpottingDeviceTest that the model
         * spells, none of them in `kws-zh-6.wav`.
         * zh-CN: 10 词运行的其他词 (路线图 P11.3.5, D188): KeywordSpottingDeviceTest 中模型可拼写的关键词, 均不在 `kws-zh-6.wav` 中.
         */
        val OTHER_KEYWORDS = listOf("文森特卡索", "周望军", "蒋友伯", "女儿", "法国", "见面会", "落实", "LIGHT UP", "LOVELY CHILD")
        const val HIT_WAIT_MILLIS = 3_000L
        const val MAX_PLAYS = 3

        /** Silence between the plays of the hit rate, longer than the gate's hangover. zh-CN: 命中率各次播放之间的静音, 长于门控的余留时间. */
        const val RATE_PAUSE_MILLIS = 2_000L

        /** A hit this much later than [HIT_WAIT_MILLIS] counts as late, not as heard. zh-CN: 晚于 [HIT_WAIT_MILLIS] 这么久以内的命中记为迟到. */
        const val LATE_WAIT_MILLIS = 5_000L

        /** The recording of the room alone (P8.1.1). zh-CN: 纯房间声录音的时长 (P8.1.1). */
        const val ROOM_MILLIS = 30_000L

        /** Time for the sheet to start reading the result aloud before it closes. zh-CN: 弹层关闭前开始朗读结果的时间. */
        const val READ_ALOUD_MILLIS = 2_500L

        /** The dialog's enter animation, before a screenshot. zh-CN: 截图前等待对话框的进入动画. */
        const val DIALOG_SETTLE_MILLIS = 500L

        /** Longer than the background block check of D76 (15 s). zh-CN: 长于 D76 的后台阻断检查 (15 s). */
        const val BLOCK_WAIT_MILLIS = 16_000L

        /** Roadmap P15.4.4: the yields of one run, and how long the rival or the real app records. zh-CN: 一次运行的让出次数, 以及对方录音的时长. */
        const val CONTENTION_RUNS = 5
        const val RIVAL_MILLIS = 3_000L
        const val REAL_RECORD_MILLIS = 6_000L

        /** P15.4.4: listening again within 5 s of the other app's end. zh-CN: 对方结束后 5 秒内重新监听. */
        const val RESUME_LIMIT_MILLIS = 5_000L

        /** The yield follows the start of a real app's recording within this time. zh-CN: 真实应用开始录音后在这段时间内让出. */
        const val YIELD_GRACE_MILLIS = 1_500L

        /** Longer than the debounce of the app's yield (about 2 s). zh-CN: 长于让出的防抖时间 (约 2 秒). */
        const val YIELD_SETTLE_MILLIS = 3_500L

        const val STOVE = "io.github.supermonster003.autojs6.plugin.three.stove.agent"
        const val TEST_PACKAGE = "io.github.supermonster003.autojs6.plugin.three.macaw.speech.test"
        val RESIDENT_IDS = setOf(ResidentNotifications.LISTENING_ID, ResidentNotifications.SPEAK_ID, ResidentNotifications.STOPPED_ID, ResidentNotifications.RESUME_ID)
    }
}
