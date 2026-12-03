package io.github.supermonster003.autojs6.plugin.three.macaw.speech

import android.content.Intent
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
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.data.SpeechPreferences
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.settings.SettingsActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Roadmap P15.6.2 (D290 - D293): the settings screen shows the system speech rate as it is, marks a rate other than
 * 1.0x, and its entry opens the system text-to-speech settings and reads the rate again on the way back. The test stores
 * rates in `Settings.Secure.TTS_DEFAULT_RATE` through the shell and restores the value it found (or its absence) after
 * every test, so a phone keeps the maintainer's rate.
 * zh-CN: 路线图 P15.6.2 (D290 - D293): 设置页如实显示系统朗读语速, 不是 1.0 倍时醒目提示, 入口打开系统文字转语音设置并在返回时重新读取. 测试经 shell 写入
 * `Settings.Secure.TTS_DEFAULT_RATE`, 每个用例结束后还原成测试前的值 (或没有值), 所以手机上维护者的语速不变.
 */
@RunWith(AndroidJUnit4::class)
class SystemSpeechRateDeviceTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix: String get() = SpeechDevice.argument("macawPrefix") ?: "rate"
    private var original: String? = null

    @Before
    fun remember() {
        original = stored()
        SpeechDevice.log("system speech rate before the test: ${original ?: "unset"}")
    }

    @After
    fun restore() {
        if (topActivity().contains(SETTINGS_PACKAGE)) AssistantDevice.shell("input keyevent KEYCODE_BACK")
        store(original)
        assertEquals("the system speech rate is restored", original, stored())
        SpeechDevice.log("system speech rate restored: ${original ?: "unset"}")
    }

    @Test
    fun theRowsShowTheSystemRateAndMarkAnUnusualOne() {
        listOf(null, "100", "200", "128", "75", "fast").forEach { raw ->
            store(raw)
            withSettings { scenario ->
                val expected = expectations(scenario, raw)
                compose.waitUntil(15_000) { rowText(SYSTEM_RATE_ROW).contains(expected.system) }
                assertTrue("rate $raw: the speed row tells both rates: ${rowText(SPEED_ROW)}", rowText(SPEED_ROW).contains(expected.speed))
                SpeechDevice.log("rate ${raw ?: "unset"}: ${rowText(SPEED_ROW).replace('\n', '|')} || ${rowText(SYSTEM_RATE_ROW).replace('\n', '|')}")
                if (raw == "200") capture(prefix, "system-rate-200")
            }
        }
    }

    @Test
    fun theEntryOpensTheSystemSettingsAndTheRowReadsTheRateOnReturn() {
        store("100")
        withSettings { scenario ->
            val normal = expectations(scenario, "100")
            compose.waitUntil(15_000) { rowText(SYSTEM_RATE_ROW).contains(normal.system) }
            compose.onNodeWithTag(SYSTEM_RATE_ROW, useUnmergedTree = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            assertTrue("the settings screen goes to the background", AssistantDevice.awaitGone(SettingsActivity::class.java.name))
            // The page first asks the engine to check its voice data (ACTION_CHECK_TTS_DATA, a short activity of the engine),
            // so the activity in front is polled until it is the page itself.
            var top = ""
            val opened = await(10_000) { topActivity().also { top = it }.let(::isSpeechSettings) }
            SpeechDevice.log("opened: $top")
            assertTrue("the text-to-speech page of the system settings is in front: $top", opened)
            // The activity resumes before its window is drawn: the screenshot waits for the window to take the focus.
            assertTrue("the system settings window has the focus", await(10_000) { isSpeechSettings(focusedWindow()) })
            Thread.sleep(800)
            capture(prefix, "tts-settings")
            store("200")
            AssistantDevice.shell("input keyevent KEYCODE_BACK")
            assertTrue("back on the settings screen", await(10_000) { AssistantDevice.resumed().any { it is SettingsActivity } })
            val faster = expectations(scenario, "200")
            compose.waitUntil(10_000) { rowText(SYSTEM_RATE_ROW).contains(faster.system) }
            assertTrue("the speed row follows: ${rowText(SPEED_ROW)}", rowText(SPEED_ROW).contains(faster.speed))
            SpeechDevice.log("after return: ${rowText(SYSTEM_RATE_ROW).replace('\n', '|')}")
        }
    }

    private class Expected(val speed: String, val system: String)

    /** The summaries for [raw], in the screen's language (it may follow AutoJs6). zh-CN: [raw] 对应的摘要, 使用设置页的语言. */
    private fun expectations(scenario: ActivityScenario<SettingsActivity>, raw: String?): Expected {
        var expected: Expected? = null
        scenario.onActivity { activity ->
            val tryout = activity.getString(R.string.settings_speed_value, SpeechPreferences(activity).speed)
            val rate = when (raw) {
                null -> 100
                else -> raw.toIntOrNull()
            }
            expected = if (rate == null) {
                Expected(activity.getString(R.string.settings_speed_summary_unknown, tryout), activity.getString(R.string.settings_system_rate_unknown))
            } else {
                val label = activity.getString(if (rate % 10 == 0) R.string.settings_speed_value else R.string.settings_speed_value_precise, rate / 100f)
                val system = when {
                    rate > 100 -> R.string.settings_system_rate_faster
                    rate < 100 -> R.string.settings_system_rate_slower
                    else -> R.string.settings_system_rate_normal
                }
                Expected(activity.getString(R.string.settings_speed_summary, tryout, label), activity.getString(system, label))
            }
        }
        return expected!!
    }

    private fun withSettings(block: (ActivityScenario<SettingsActivity>) -> Unit) =
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
            compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag(SYSTEM_RATE_ROW)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(SYSTEM_RATE_ROW).performScrollTo()
            block(scenario)
        }

    /** The merged texts of a row: its title and summary. zh-CN: 一行合并后的文字: 标题与摘要. */
    private fun rowText(tag: String): String = runCatching {
        compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("\n") { it.text }
    }.getOrNull().orEmpty()

    private fun stored(): String? = AssistantDevice.shell("settings get secure $KEY").trim().takeUnless { it.isEmpty() || it == "null" }

    private fun store(value: String?) {
        if (value == null) AssistantDevice.shell("settings delete secure $KEY") else AssistantDevice.shell("settings put secure $KEY $value")
    }

    /** The resumed activity on top, from the activity manager. zh-CN: 活动管理器报告的顶层已恢复活动. */
    private fun topActivity(): String = AssistantDevice.shell("dumpsys activity activities").lineSequence()
        .firstOrNull { it.contains("topResumedActivity=") || it.contains("mResumedActivity:") }.orEmpty().trim()

    private fun isSpeechSettings(line: String): Boolean =
        line.contains(SETTINGS_PACKAGE) && (line.contains("TextToSpeech") || line.contains("Tts", ignoreCase = true))

    /** The window with the input focus, from the window manager. zh-CN: 窗口管理器报告的焦点窗口. */
    private fun focusedWindow(): String = AssistantDevice.shell("dumpsys window").lineSequence()
        .firstOrNull { it.contains("mCurrentFocus=") }.orEmpty().trim()

    private fun await(millis: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(200)
        }
        return condition()
    }

    private companion object {
        const val KEY = "tts_default_rate"
        const val SETTINGS_PACKAGE = "com.android.settings"
        const val SPEED_ROW = "macaw.settings.speed"
        const val SYSTEM_RATE_ROW = "macaw.settings.systemRate"
    }
}
