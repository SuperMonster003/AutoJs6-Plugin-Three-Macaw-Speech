package io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.settings

import io.github.supermonster003.autojs6.plugin.three.macaw.speech.RepositoryFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Roadmap P15.6.2 (D290 - D293): how the settings screen shows the system speech rate.
 * zh-CN: 路线图 P15.6.2 (D290 - D293): 设置页如何显示系统朗读语速.
 */
class SystemSpeechRateTest {

    @Test
    fun `a system that never stored a rate reads at the normal rate`() {
        assertEquals(SystemSpeechRate.NORMAL, SystemSpeechRate.parse(null))
        assertEquals(SystemSpeechRate.Tone.NORMAL, SystemSpeechRate.tone(SystemSpeechRate.parse(null)))
    }

    @Test
    fun `stored rates are read as whole numbers`() {
        assertEquals(200, SystemSpeechRate.parse("200"))
        assertEquals(128, SystemSpeechRate.parse(" 128 "))
        assertEquals(75, SystemSpeechRate.parse("75"))
    }

    @Test
    fun `a value that is not a positive whole number falls back to unknown`() {
        listOf("", "0", "-50", "1.5", "fast").forEach { raw ->
            assertNull(raw, SystemSpeechRate.parse(raw))
            assertEquals(raw, SystemSpeechRate.Tone.UNKNOWN, SystemSpeechRate.tone(SystemSpeechRate.parse(raw)))
        }
    }

    @Test
    fun `only a known rate other than 1x is marked`() {
        assertFalse(SystemSpeechRate.warns(100))
        assertFalse(SystemSpeechRate.warns(null))
        assertTrue(SystemSpeechRate.warns(200))
        assertTrue(SystemSpeechRate.warns(101))
        assertTrue(SystemSpeechRate.warns(75))
        assertEquals(SystemSpeechRate.Tone.FASTER, SystemSpeechRate.tone(128))
        assertEquals(SystemSpeechRate.Tone.SLOWER, SystemSpeechRate.tone(99))
        assertEquals(SystemSpeechRate.Tone.UNKNOWN, SystemSpeechRate.tone(null))
    }

    @Test
    fun `rates are shown exactly, with one decimal for whole tenths`() {
        mapOf(
            100 to "1.0x", 200 to "2.0x", 250 to "2.5x", 600 to "6.0x", 10 to "0.1x",
            128 to "1.28x", 75 to "0.75x", 101 to "1.01x", 5 to "0.05x",
        ).forEach { (rate, shown) -> assertEquals("$rate", shown, show(rate, "%1\$.1fx", "%1\$.2fx")) }
    }

    @Test
    fun `every language writes the precise rate with two decimals and the rate with one`() {
        (LOCALE_DIRECTORIES + "values").forEach { directory ->
            val strings = RepositoryFiles.strings(directory)
            val one = strings.getValue("settings_speed_value")
            val two = strings.getValue("settings_speed_value_precise")
            assertTrue("$directory: $one", one.contains("%1\$.1f"))
            assertEquals("$directory: the precise rate differs from the rate only in its decimals", one.replace("%1\$.1f", "%1\$.2f"), two)
            assertEquals(directory, show(128, one, two).replace(Regex("[^0-9.]"), ""), "1.28")
            listOf("settings_system_rate_normal", "settings_system_rate_faster", "settings_system_rate_slower").forEach { name ->
                assertTrue("$directory $name", strings.getValue(name).startsWith("%1\$s, "))
            }
            assertTrue("$directory settings_speed_summary", strings.getValue("settings_speed_summary").let { it.contains("%1\$s") && it.contains("%2\$s") })
            assertTrue("$directory settings_speed_summary_unknown", strings.getValue("settings_speed_summary_unknown").contains("%1\$s"))
        }
    }

    private fun show(rate: Int, one: String, two: String): String =
        String.format(Locale.ROOT, if (SystemSpeechRate.decimals(rate) == 1) one else two, SystemSpeechRate.multiple(rate))

    private companion object {
        val LOCALE_DIRECTORIES = listOf(
            "values-ar", "values-en", "values-es", "values-fr", "values-ja", "values-ko", "values-ru",
            "values-zh", "values-zh-rHK", "values-zh-rTW",
        )
    }
}
