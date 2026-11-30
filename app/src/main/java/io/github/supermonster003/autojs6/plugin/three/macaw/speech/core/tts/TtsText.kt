package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.tts

/**
 * What a chunk of text is rewritten to before it reaches a model (roadmap P14.4, D238), so that it is read the way it is
 * written. Two independent rules:
 * - [Rules.chinese], for models that speak Chinese, in chunks with Chinese characters: `85%` becomes the spoken order
 *   (`百分之85`), degrees become words (`26℃` -> `26摄氏度`), ranges and signs of both
 *   included, and the commas of `2,500` are removed. The rule FSTs of the models read the numbers that remain.
 * - [Rules.marks], for [SPOKEN_MARKS] models whose tokens for quotes, brackets, dashes, ellipses and signs such as `*`
 *   or `#` are spoken as extra syllables or English words: they are dropped, or become a comma or a full stop where they
 *   stand for a pause.
 * The text is only changed for the engine; progress is reported in positions of the original. Pure Kotlin.
 * zh-CN: 一段文本交给模型之前的改写 (路线图 P14.4, D238), 使读法与写法一致. 两条互不相关的规则:
 * - [Rules.chinese], 用于会说中文的模型, 段中含汉字时: `85%` 改为口语顺序 (百分之 85), 温度改为文字 (26 摄氏度), 二者的范围与正负号一并处理, `2,500` 去掉
 *   逗号. 剩下的数字由模型的规则 FST 读出.
 * - [Rules.marks], 用于 [SPOKEN_MARKS] 中的模型, 它们会把引号, 括号, 破折号, 省略号以及 `*` `#` 之类的符号读成多余的音节或英文词: 去掉这些符号,
 *   表示停顿的改为逗号或句号.
 * 改写只影响交给引擎的文本; 进度仍以原文位置报告. 纯 Kotlin.
 */
object TtsText {

    data class Rules(val chinese: Boolean = false, val marks: Boolean = false)

    /** Models that speak their tokens for quotes, dashes and other marks. zh-CN: 会把引号, 破折号等符号读出来的模型. */
    val SPOKEN_MARKS = setOf("tts.matcha.icefall.zh-en")

    fun rules(modelId: String, languages: List<String>): Rules =
        Rules(chinese = languages.any { it.substringBefore('-') == "zh" }, marks = modelId in SPOKEN_MARKS)

    fun prepare(text: String, rules: Rules): String {
        val han = text.any(::isHan)
        val spoken = if (rules.chinese && han) chineseReadings(text) else text
        return if (rules.marks) withoutMarks(spoken, if (han) '\uff0c' else ',', if (han) '\u3002' else '.') else spoken
    }

    private const val NUMBER = "[0-9]+(?:\\.[0-9]+)?"
    private const val MINUS = "[-\u2212\uff0d]"
    private const val RANGE = " ?[-\u2013\u2014\uff0d~\uff5e\u81f3\u5230] ?"
    private const val PERCENT = "[%\uff05]"
    private const val CELSIUS = "(?:\u2103|\u00b0C)"

    /** Not in the middle of a word, a number or a range. zh-CN: 不在词, 数字或范围的中间. */
    private const val NOT_JOINED = "(?<![0-9A-Za-z.%\uff05\u2103])"

    private val THOUSANDS = Regex("(?<![0-9.])(?<![0-9],)[0-9]{1,3}(?:,[0-9]{3})+(?![0-9]|,[0-9])")
    private val PERCENT_RANGE = Regex("($NUMBER) ?$PERCENT?$RANGE($NUMBER) ?$PERCENT")
    private val PERCENT_ONE = Regex("(?:$NOT_JOINED($MINUS))?($NUMBER) ?$PERCENT")
    private val CELSIUS_RANGE = Regex("(?:$NOT_JOINED($MINUS))?($NUMBER) ?$CELSIUS?$RANGE($MINUS?)($NUMBER) ?$CELSIUS")
    private val CELSIUS_ONE = Regex("(?:$NOT_JOINED($MINUS))?($NUMBER) ?$CELSIUS")
    private val CELSIUS_SIGN = Regex(CELSIUS)
    private val DEGREES = Regex("(?<=[0-9]) ?\u00b0")
    private val DIGIT_RANGE = Regex("(?<=[0-9]) ?[~\uff5e\u2013\u2014] ?(?=[0-9])")

    private fun chineseReadings(text: String): String {
        var result = text
        result = THOUSANDS.replace(result) { it.value.replace(",", "") }
        result = PERCENT_RANGE.replace(result) { "$PERCENT_WORD${it.groupValues[1]}$TO$PERCENT_WORD${it.groupValues[2]}" }
        result = PERCENT_ONE.replace(result) { (if (it.groupValues[1].isEmpty()) "" else NEGATIVE) + PERCENT_WORD + it.groupValues[2] }
        result = CELSIUS_RANGE.replace(result) { match ->
            val (minus, from, secondMinus, to) = match.destructured
            degrees(minus, from) + TO + degrees(secondMinus, to) + CELSIUS_WORD
        }
        result = CELSIUS_ONE.replace(result) { degrees(it.groupValues[1], it.groupValues[2]) + CELSIUS_WORD }
        result = CELSIUS_SIGN.replace(result, CELSIUS_WORD)
        result = DEGREES.replace(result, DEGREES_WORD)
        return DIGIT_RANGE.replace(result, TO)
    }

    private fun degrees(minus: String, number: String): String = (if (minus.isEmpty()) "" else BELOW_ZERO) + number

    // 百分之, 负, 到, 摄氏度, 度, 零下: the words of the readings.
    private const val PERCENT_WORD = "\u767e\u5206\u4e4b"
    private const val NEGATIVE = "\u8d1f"
    private const val TO = "\u5230"
    private const val CELSIUS_WORD = "\u6444\u6c0f\u5ea6"
    private const val DEGREES_WORD = "\u5ea6"
    private const val BELOW_ZERO = "\u96f6\u4e0b"

    /** Marks that say nothing. zh-CN: 不表示任何读音的符号. */
    private const val DROPPED = "\"\u201c\u201d\u201e\u201f()*#~`\\^_|\u00a5\u00b0"

    /** Marks that stand for a pause. zh-CN: 表示停顿的符号. */
    private const val PAUSES = "\u2014\u2013\u2015\u2500\u2192\u2190\u2191\u2193\u2197\u2198"

    private const val ELLIPSIS = '\u2026'
    private const val STOPS = ".,!?;:\u3002\uff0c\uff01\uff1f\uff1b\uff1a\u3001"

    private fun withoutMarks(text: String, comma: Char, stop: Char): String {
        val out = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val c = text[index]
            val start = index++
            when {
                c == ELLIPSIS || (c in ".\u3002" && text.getOrNull(index) == c) -> {
                    while (index < text.length && (text[index] == ELLIPSIS || text[index] in ".\u3002")) index++
                    pause(out, text, index, if (saysMore(text, index)) comma else stop)
                }
                c in PAUSES || (c == '-' && text.getOrNull(index) == '-') -> {
                    while (index < text.length && (text[index] in PAUSES || text[index] == '-')) index++
                    if (saysMore(text, index)) pause(out, text, index, comma)
                }
                c == '/' && !(isAscii(text.getOrNull(start - 1)) && isAscii(text.getOrNull(index))) ->
                    if (saysMore(text, index)) pause(out, text, index, comma)
                // The contraction of an English word; as a quotation mark it is not a token of the models and is skipped by them.
                c == '\u2019' && isAscii(text.getOrNull(start - 1)) && isAscii(text.getOrNull(index)) -> out.append('\'')
                c in DROPPED -> {
                    while (index < text.length && text[index] in DROPPED) index++
                    if (isAscii(out.lastOrNull()) && isAscii(text.getOrNull(index))) out.append(' ')
                }
                else -> out.append(c)
            }
        }
        return out.toString().trim()
    }

    /** Whether anything is left to say from [index] on. zh-CN: 从 [index] 起是否还有可读的内容. */
    private fun saysMore(text: String, index: Int): Boolean = (index until text.length).any { text[it].isLetterOrDigit() }

    /** Adds [mark] unless the text starts here or a punctuation mark is next to it. zh-CN: 加入 [mark], 除非位于开头或旁边已有标点. */
    private fun pause(out: StringBuilder, text: String, next: Int, mark: Char) {
        val before = out.trimEnd().lastOrNull() ?: return
        if (before in STOPS) return
        val after = (next until text.length).firstOrNull { !text[it].isWhitespace() && text[it] !in DROPPED }?.let { text[it] }
        if (after == null || after !in STOPS) out.append(mark)
    }

    private fun isAscii(c: Char?): Boolean = c != null && (c in '0'..'9' || c in 'a'..'z' || c in 'A'..'Z')

    private fun isHan(c: Char): Boolean = c in '\u4e00'..'\u9fff' || c in '\u3400'..'\u4dbf'
}
