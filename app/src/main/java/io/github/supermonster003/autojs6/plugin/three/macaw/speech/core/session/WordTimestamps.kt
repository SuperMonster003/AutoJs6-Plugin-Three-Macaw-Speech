package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioInput
import org.autojs.plugin.speech.api.SpeechErrorCodes
import java.text.Normalizer
import java.util.Locale

/**
 * One element of a result's `words` (roadmap D256 - D259): it starts at the UTF-16 [offset] of the segment text and runs
 * to the next element's offset (the last one to the end of the text), so the element texts joined give the segment text
 * (D257). [startMillis] comes from the engine; [endMillis] is the next element's start, the last one the segment's end.
 * zh-CN: 结果 `words` 的一个元素 (路线图 D256 - D259): 从段文字的 UTF-16 下标 [offset] 开始, 到下一个元素的下标为止 (最后一个到文字末尾),
 * 因此各元素的文字拼起来等于段文字 (D257). [startMillis] 来自引擎; [endMillis] 是下一个元素的起点, 最后一个取该段的终点.
 */
data class Word(val offset: Int, val startMillis: Long, val endMillis: Long)

/**
 * Turns the token start times of an engine into the `words` of one final text (roadmap D257 - D260). The text is split
 * as D258 says (one element per CJK ideograph or kana, Thai / Lao / Khmer / Myanmar at the engine's token boundaries,
 * other scripts per space separated run, punctuation with the element before it except opening punctuation), and its
 * letters and digits are matched one by one with those of the tokens (D260: NFKC, lower case, letters and digits only;
 * byte fallback tokens rebuilt as UTF-8). Pure Kotlin.
 * zh-CN: 把引擎的 token 起始时间转为一句定稿文字的 `words` (路线图 D257 - D260). 文字按 D258 切分 (汉字与假名每字一个元素, 泰文 / 老挝文 /
 * 高棉文 / 缅甸文按引擎 token 的边界, 其余文字按空格隔开的一串, 标点归前一个元素, 开头类标点除外), 其字母数字与 token 的字母数字逐个匹配
 * (D260: NFKC, 小写, 只留字母与数字; 字节回退 token 按 UTF-8 拼回). 纯 Kotlin.
 */
object WordTimestamps {

    /** D261 (2): the model gave no token times. zh-CN: D261 (2): 模型没有给 token 时间. */
    const val NO_TIMES_MESSAGE = "The model gives no word timestamps; results come without \"words\""

    /** D261 (3): a segment whose text and tokens did not match. zh-CN: D261 (3): 文字与 token 对不上的段. */
    const val MISMATCH_MESSAGE = "The word timestamps of a segment did not match its text; that segment comes without \"words\""

    /**
     * The elements of [text] with the times of [times] (token starts in session samples), clamped to [startMillis] -
     * [endMillis] and never decreasing; null when the letters and digits of the text and the tokens differ (D260). A text
     * without letters or digits is one element with the segment's times (D258).
     * zh-CN: [text] 的各元素, 时间取自 [times] (token 起点, 会话采样), 钳位到 [startMillis] - [endMillis] 并保持单调不减; 文字与 token 的
     * 字母数字不一致时为 null (D260). 没有字母数字的文字是一个元素, 时间取段的起止 (D258).
     */
    fun align(text: String, times: TokenTimes, startMillis: Long, endMillis: Long): List<Word>? {
        val end = maxOf(startMillis, endMillis)
        if (text.isEmpty()) return emptyList()
        val points = points(text)
        val alnums = points.indices.filter { points[it].kind == ALNUM }
        if (alnums.isEmpty()) return listOf(Word(0, startMillis, end))
        val chars = tokenChars(times) ?: return null
        val sample = LongArray(alnums.size)
        val token = IntArray(alnums.size)
        var cursor = 0
        alnums.forEachIndexed { n, at ->
            val norm = points[at].norm
            for (k in norm.indices) {
                if (cursor >= chars.size || chars[cursor].char != norm[k]) return null
                if (k == 0) {
                    sample[n] = chars[cursor].sample
                    token[n] = chars[cursor].token
                }
                cursor++
            }
        }
        if (cursor != chars.size) return null

        val offsets = ArrayList<Int>()
        val starts = ArrayList<Long>()
        var previous = startMillis
        alnums.forEachIndexed { n, at ->
            val point = points[at]
            val anchor = n == 0 || run {
                val before = points[alnums[n - 1]]
                val gap = (alnums[n - 1] + 1 until at).any { points[it].kind == WS }
                when (point.group) {
                    CJK -> true
                    SEA -> gap || before.group != SEA || token[n] != token[n - 1]
                    else -> gap || before.group != OTHER_SCRIPT
                }
            }
            if (!anchor) return@forEachIndexed
            offsets += if (n == 0) 0 else points[elementStart(points, at)].index
            val time = AudioInput.millis(sample[n]).coerceIn(startMillis, end)
            previous = maxOf(previous, time)
            starts += previous
        }
        return offsets.indices.map { i -> Word(offsets[i], starts[i], if (i + 1 < starts.size) starts[i + 1] else end) }
    }

    /**
     * The point at which the element of the anchor at [at] begins (D258): punctuation before it stays with the element
     * before, except opening punctuation (Ps / Pi) and all of a run that starts after white space (such as the Spanish inverted question mark); then the
     * white space before it, which a space separated element keeps at its start (D257).
     * zh-CN: 位于 [at] 的锚点所在元素的起点 (D258): 它之前的标点归前一个元素, 开头类标点 (Ps / Pi) 与紧跟空白的一整串 (如西班牙文的倒问号) 除外;
     * 再往前带上空白, 以空格分词的元素把它放在开头 (D257).
     */
    private fun elementStart(points: List<Point>, at: Int): Int {
        var blockStart = at
        while (blockStart > 0 && points[blockStart - 1].kind.let { it == OTHER || it == MARK }) blockStart--
        var start = at
        if (blockStart == 0 || points[blockStart - 1].kind == WS) {
            start = blockStart
        } else {
            while (start > blockStart && points[start - 1].kind == OTHER && isOpening(points[start - 1].code)) start--
        }
        if (start == blockStart) while (start > 0 && points[start - 1].kind == WS) start--
        return start
    }

    private class Point(val index: Int, val code: Int, val kind: Int, val group: Int, val norm: String)

    private class TokenChar(val char: Char, val sample: Long, val token: Int)

    private fun points(text: String): List<Point> {
        val out = ArrayList<Point>(text.length)
        var index = 0
        while (index < text.length) {
            val code = text.codePointAt(index)
            val norm = normalize(code)
            val kind = when {
                Character.isWhitespace(code) || Character.isSpaceChar(code) -> WS
                norm.isNotEmpty() -> ALNUM
                Character.getType(code).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() || it == Character.ENCLOSING_MARK.toInt() || it == Character.FORMAT.toInt() } -> MARK
                else -> OTHER
            }
            out += Point(index, code, kind, group(code), norm)
            index += Character.charCount(code)
        }
        return out
    }

    /** The letters and digits of the tokens, each with its token's start (D260). zh-CN: 各 token 的字母数字, 各带所在 token 的起点 (D260). */
    private fun tokenChars(times: TokenTimes): List<TokenChar>? {
        val out = ArrayList<TokenChar>()
        val pending = java.io.ByteArrayOutputStream()
        var expected = 0
        var pendingSample = 0L
        var pendingToken = 0
        times.tokens.forEachIndexed { k, token ->
            if (token.startsWith("<|") && token.endsWith("|>")) return@forEachIndexed
            val byte = byteToken(token)
            if (byte == null) {
                if (pending.size() > 0) return null
                emit(token, times.starts[k], k, out)
                return@forEachIndexed
            }
            if (pending.size() == 0) {
                expected = utf8Length(byte) ?: return null
                pendingSample = times.starts[k]
                pendingToken = k
            } else if (byte and 0xC0 != 0x80) {
                return null
            }
            pending.write(byte)
            if (pending.size() == expected) {
                emit(String(pending.toByteArray(), Charsets.UTF_8), pendingSample, pendingToken, out)
                pending.reset()
            }
        }
        return if (pending.size() > 0) null else out
    }

    private fun emit(token: String, sample: Long, index: Int, out: MutableList<TokenChar>) {
        var i = 0
        while (i < token.length) {
            val code = token.codePointAt(i)
            for (char in normalize(code)) out += TokenChar(char, sample, index)
            i += Character.charCount(code)
        }
    }

    /** `<0xE4>` to 0xE4, else null. zh-CN: `<0xE4>` 转为 0xE4, 否则为 null. */
    private fun byteToken(token: String): Int? {
        if (token.length != 6 || !token.startsWith("<0x") || !token.endsWith(">")) return null
        return token.substring(3, 5).toIntOrNull(16)
    }

    private fun utf8Length(first: Int): Int? = when {
        first and 0x80 == 0 -> 1
        first and 0xE0 == 0xC0 -> 2
        first and 0xF0 == 0xE0 -> 3
        first and 0xF8 == 0xF0 -> 4
        else -> null
    }

    /** NFKC, lower case, letters and digits only (D260). zh-CN: NFKC, 小写, 只留字母与数字 (D260). */
    private fun normalize(code: Int): String {
        if (code < 0x80) {
            val char = code.toChar()
            return if (char.isLetterOrDigit()) char.lowercaseChar().toString() else ""
        }
        val folded = Normalizer.normalize(String(Character.toChars(code)), Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        val out = StringBuilder(folded.length)
        var i = 0
        while (i < folded.length) {
            val c = folded.codePointAt(i)
            if (Character.isLetterOrDigit(c)) out.appendCodePoint(c)
            i += Character.charCount(c)
        }
        return out.toString()
    }

    private fun group(code: Int): Int = when (Character.UnicodeScript.of(code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> CJK
        Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR -> SEA
        else -> if (Character.getType(code) == Character.MODIFIER_LETTER.toInt() && (code in 0x3000..0x30FF || code in 0xFF61..0xFF9F)) CJK else OTHER_SCRIPT
    }

    private fun isOpening(code: Int): Boolean = Character.getType(code).let {
        it == Character.START_PUNCTUATION.toInt() || it == Character.INITIAL_QUOTE_PUNCTUATION.toInt()
    }

    private const val WS = 0
    private const val ALNUM = 1
    private const val MARK = 2
    private const val OTHER = 3

    private const val OTHER_SCRIPT = 0
    private const val CJK = 1
    private const val SEA = 2
}

/**
 * The `words` of the finals of one dictation, with each D261 warning at most once (before the final it concerns).
 * zh-CN: 一个听写的各 `final` 的 `words`, D261 的每种警告至多一次 (在相关的 `final` 之前发出).
 */
internal class WordTiming(private val sink: DictationSink) {
    private var noTimes = false
    private var mismatch = false

    fun words(text: String, times: TokenTimes?, startMillis: Long, endMillis: Long): List<Word>? {
        if (times == null) {
            if (!noTimes) sink.warning(SpeechErrorCodes.FEATURE_UNAVAILABLE, WordTimestamps.NO_TIMES_MESSAGE)
            noTimes = true
            return null
        }
        val words = WordTimestamps.align(text, times, startMillis, endMillis)
        if (words == null) {
            if (!mismatch) sink.warning(SpeechErrorCodes.FEATURE_UNAVAILABLE, WordTimestamps.MISMATCH_MESSAGE)
            mismatch = true
        }
        return words
    }
}
