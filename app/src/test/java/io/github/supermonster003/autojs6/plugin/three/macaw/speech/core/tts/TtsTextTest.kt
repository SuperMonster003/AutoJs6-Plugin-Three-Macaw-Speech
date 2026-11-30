package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.tts

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a chunk becomes before a model reads it (roadmap P14.4, D238): the Chinese readings of percentages, degrees and
 * thousands, and the marks the default Chinese voice would speak.
 * zh-CN: 一段文本在模型朗读之前的改写 (路线图 P14.4, D238): 百分数, 温度与千分位的中文读法, 以及默认中文音色会读出来的符号.
 */
class TtsTextTest {

    private val chinese = TtsText.Rules(chinese = true)
    private val both = TtsText.Rules(chinese = true, marks = true)

    private fun check(rules: TtsText.Rules, vararg cases: Pair<String, String>) =
        cases.forEach { (text, expected) -> assertEquals(text, expected, TtsText.prepare(text, rules)) }

    @Test
    fun `models get the rules of their languages and their tokens`() {
        assertEquals(both, TtsText.rules("tts.matcha.icefall.zh-en", listOf("zh", "en")))
        assertEquals(chinese, TtsText.rules("tts.vits.melo.zh-en", listOf("zh", "en")))
        assertEquals(chinese, TtsText.rules("imported.voice", listOf("en", "zh-CN")))
        assertEquals(TtsText.Rules(), TtsText.rules("tts.vits.piper.en_US-lessac-medium", listOf("en")))
    }

    @Test
    fun `models without rules get the text as it is`() = check(
        TtsText.Rules(),
        "\u201c\u5269\u4f59 85%\u201d\u2014\u201426\u2103" to "\u201c\u5269\u4f59 85%\u201d\u2014\u201426\u2103",
    )

    @Test
    fun `percentages are read in the Chinese order`() = check(
        chinese,
        "\u7535\u91cf\u8fd8\u5269 85%\u3002" to "\u7535\u91cf\u8fd8\u5269 \u767e\u5206\u4e4b85\u3002",
        "\u7535\u91cf\u8fd8\u526985 %" to "\u7535\u91cf\u8fd8\u5269\u767e\u5206\u4e4b85",
        "\u589e\u957f\u4e863.5\uff05" to "\u589e\u957f\u4e86\u767e\u5206\u4e4b3.5",
        "\u4eca\u5929\u6da8\u5e45-5%" to "\u4eca\u5929\u6da8\u5e45\u8d1f\u767e\u5206\u4e4b5",
        "\u5927\u7ea63%-5%\u7684\u4eba" to "\u5927\u7ea6\u767e\u5206\u4e4b3\u5230\u767e\u5206\u4e4b5\u7684\u4eba",
        "\u5927\u7ea63~5%\u7684\u4eba" to "\u5927\u7ea6\u767e\u5206\u4e4b3\u5230\u767e\u5206\u4e4b5\u7684\u4eba",
        "\u4ece10%\u523020%" to "\u4ece\u767e\u5206\u4e4b10\u5230\u767e\u5206\u4e4b20",
        "%\u662f\u767e\u5206\u53f7" to "%\u662f\u767e\u5206\u53f7",
        "Battery 85% left." to "Battery 85% left.",
    )

    @Test
    fun `degrees are read as words`() = check(
        chinese,
        "\u4eca\u592926\u2103" to "\u4eca\u592926\u6444\u6c0f\u5ea6",
        "\u4eca\u592926\u00b0C" to "\u4eca\u592926\u6444\u6c0f\u5ea6",
        "\u6700\u4f4e-5\u2103" to "\u6700\u4f4e\u96f6\u4e0b5\u6444\u6c0f\u5ea6",
        "\u6c14\u6e29-5~3\u2103" to "\u6c14\u6e29\u96f6\u4e0b5\u52303\u6444\u6c0f\u5ea6",
        "\u6c14\u6e29-5\u2103~-2\u2103" to "\u6c14\u6e29\u96f6\u4e0b5\u5230\u96f6\u4e0b2\u6444\u6c0f\u5ea6",
        "\u6c14\u6e29 20-26\u2103" to "\u6c14\u6e29 20\u523026\u6444\u6c0f\u5ea6",
        "\u5355\u4f4d\u662f\u2103" to "\u5355\u4f4d\u662f\u6444\u6c0f\u5ea6",
        "\u8f6c\u523045\u00b0" to "\u8f6c\u523045\u5ea6",
    )

    @Test
    fun `thousands lose their commas and ranges are spoken`() = check(
        chinese,
        "\u4e00\u51712,500\u5143" to "\u4e00\u51712500\u5143",
        "\u4e00\u51711,234,567.89\u5143" to "\u4e00\u51711234567.89\u5143",
        "\u7f16\u53f71,2,3" to "\u7f16\u53f71,2,3",
        "\u7f16\u53f712,3456" to "\u7f16\u53f712,3456",
        "\u9700\u898110~20\u5206\u949f" to "\u9700\u898110\u523020\u5206\u949f",
        "2020\u20142024\u5e74" to "2020\u52302024\u5e74",
        "\u65e5\u671f\u662f2026-11-30" to "\u65e5\u671f\u662f2026-11-30",
        "\u73b0\u5728\u662f12:30" to "\u73b0\u5728\u662f12:30",
        "About 2,500 people." to "About 2,500 people.",
    )

    @Test
    fun `marks are only dropped for the models that speak them`() = check(
        chinese,
        "\u4ed6\u8bf4\u201c\u4f60\u597d\u201d\u2014\u2014\u7136\u540e\u8d70\u4e86\u2026\u2026" to "\u4ed6\u8bf4\u201c\u4f60\u597d\u201d\u2014\u2014\u7136\u540e\u8d70\u4e86\u2026\u2026",
    )

    @Test
    fun `quotes and brackets disappear`() = check(
        both,
        "\u4ed6\u8bf4\uff1a\u201c\u4f60\u597d\uff0c\u4e16\u754c\u3002\u201d" to "\u4ed6\u8bf4\uff1a\u4f60\u597d\uff0c\u4e16\u754c\u3002",
        "\u6253\u5f00\"\u8bbe\u7f6e\"\u5e94\u7528" to "\u6253\u5f00\u8bbe\u7f6e\u5e94\u7528",
        "\u82f9\u679c(\u7ea2\u8272\u7684)\u5f88\u597d\u5403" to "\u82f9\u679c\u7ea2\u8272\u7684\u5f88\u597d\u5403",
        "say \"hello\" to him" to "say hello to him",
        "it\u2019s fine" to "it's fine",
        "\u201c" to "",
    )

    @Test
    fun `dashes, arrows and ellipses become pauses`() = check(
        both,
        "\u4eca\u5929\u7684\u4efb\u52a1\u2014\u2014\u5199\u62a5\u544a\u2014\u2014\u5df2\u7ecf\u5b8c\u6210" to "\u4eca\u5929\u7684\u4efb\u52a1\uff0c\u5199\u62a5\u544a\uff0c\u5df2\u7ecf\u5b8c\u6210",
        "\u2014\u2014\u4f60\u597d" to "\u4f60\u597d",
        "\u4f60\u597d\uff0c\u2014\u2014\u4e16\u754c" to "\u4f60\u597d\uff0c\u4e16\u754c",
        "\u4f60\u597d\u2014\u2014\uff0c\u4e16\u754c" to "\u4f60\u597d\uff0c\u4e16\u754c",
        "\u4f60\u597d\u2014\u2014" to "\u4f60\u597d",
        "\u8ba9\u6211\u60f3\u60f3\u2026\u2026\u597d\u7684" to "\u8ba9\u6211\u60f3\u60f3\uff0c\u597d\u7684",
        "\u8ba9\u6211\u60f3\u60f3\u2026\u2026" to "\u8ba9\u6211\u60f3\u60f3\u3002",
        "\u8ba9\u6211\u60f3\u60f3\u2026\u2026\u201d" to "\u8ba9\u6211\u60f3\u60f3\u3002",
        "\u8ba9\u6211\u60f3\u60f3...\u597d\u7684" to "\u8ba9\u6211\u60f3\u60f3\uff0c\u597d\u7684",
        "\u597d\u7684\u3002\u3002\u3002" to "\u597d\u7684\u3002",
        "\u8bbe\u7f6e\u2192\u663e\u793a\u2192\u4eae\u5ea6" to "\u8bbe\u7f6e\uff0c\u663e\u793a\uff0c\u4eae\u5ea6",
        "well -- fine" to "well , fine",
        "Wait..." to "Wait.",
    )

    @Test
    fun `signs of formatted text are not read`() = check(
        both,
        "**\u91cd\u70b9**\uff1a\u660e\u5929\u5f00\u4f1a" to "\u91cd\u70b9\uff1a\u660e\u5929\u5f00\u4f1a",
        "# \u4eca\u5929\u7684\u5b89\u6392" to "\u4eca\u5929\u7684\u5b89\u6392",
        "`npm install` \u547d\u4ee4" to "npm install \u547d\u4ee4",
        "3*4" to "3 4",
        "file_name" to "file name",
        "\u548c/\u6216" to "\u548c\uff0c\u6216",
        "\u65f6\u901f60km/h" to "\u65f6\u901f60km/h",
        "\u7535\u91cf\u201c85%\u201d\u2026\u2026\u8fd8\u80fd\u7528~" to "\u7535\u91cf\u767e\u5206\u4e4b85\uff0c\u8fd8\u80fd\u7528",
    )
}
