package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.audio.AudioInput
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The split of a final text into `words` and their times (roadmap P15.3.4, D257 - D261): subwords merged into words with
 * their punctuation and in any case, CJK per character, Thai at the token boundaries, the clamp into the segment, byte
 * tokens, mismatches and the warnings.
 * zh-CN: 定稿文字切分为 `words` 及其时间 (路线图 P15.3.4, D257 - D261): 子词并成词 (带标点, 大小写不同), 汉字按字, 泰文按 token 边界,
 * 钳位到段内, 字节 token, 对不上的情况与警告.
 */
class WordTimestampsTest {

    /** Tokens starting at the given milliseconds (session time). zh-CN: 在给定毫秒 (会话时间) 开始的 token. */
    private fun times(vararg tokens: Pair<String, Long>) = TokenTimes(tokens.map { it.first }, LongArray(tokens.size) { AudioInput.samples(tokens[it].second) })

    /** The element texts of [words] in [text]. zh-CN: [words] 在 [text] 中的各元素文字. */
    private fun texts(text: String, words: List<Word>) = words.indices.map { text.substring(words[it].offset, words.getOrNull(it + 1)?.offset ?: text.length) }

    private fun align(text: String, times: TokenTimes, start: Long = 0, end: Long = 10_000): List<Word> =
        requireNotNull(WordTimestamps.align(text, times, start, end)) { "no words for $text" }

    @Test
    fun `english subwords become words with their punctuation and leading space`() {
        val text = "Hello, World. HOW are you?"
        val words = align(text, times("▁HE" to 100, "LLO" to 140, "▁WOR" to 600, "LD" to 680, "▁how" to 1200, "▁ARE" to 1400, "▁Y" to 1600, "OU" to 1640), end = 2000)
        assertEquals(listOf("Hello,", " World.", " HOW", " are", " you?"), texts(text, words))
        assertEquals(listOf(100L, 600L, 1200L, 1400L, 1600L), words.map { it.startMillis })
        assertEquals("each end is the next start, the last the segment end", listOf(600L, 1200L, 1400L, 1600L, 2000L), words.map { it.endMillis })
        assertEquals(text, texts(text, words).joinToString(""))
    }

    @Test
    fun `chinese is one element per character, punctuation with the character before`() {
        val text = "你好, 世界\u3002"
        val words = align(text, times("你" to 300, "好" to 500, "世" to 900, "界" to 1100), start = 200, end = 1500)
        assertEquals(listOf("你", "好,", " 世", "界\u3002"), texts(text, words))
        assertEquals(listOf(300L, 500L, 900L, 1100L), words.map { it.startMillis })
        assertEquals(1500L, words.last().endMillis)
    }

    @Test
    fun `kana are per character and latin inside chinese is one word`() {
        val text = "我用 Kotlin 写AI代码"
        val words = align(text, times("我" to 0, "用" to 100, "▁KOT" to 200, "LIN" to 260, "写" to 400, "▁A" to 500, "I" to 520, "代" to 600, "码" to 700))
        assertEquals(listOf("我", "用", " Kotlin", " 写", "AI", "代", "码"), texts(text, words))
        val kana = "ありがとう"
        assertEquals(5, align(kana, times("あり" to 0, "が" to 100, "とう" to 200)).size)
    }

    @Test
    fun `opening punctuation and a run after white space go with the next element`() {
        val spanish = "Hola. \u00BFCómo estás?"
        assertEquals(listOf("Hola.", " \u00BFCómo", " estás?"), texts(spanish, align(spanish, times("▁HOLA" to 0, "▁CÓ" to 400, "MO" to 450, "▁ES" to 700, "TÁS" to 760))))
        val brackets = "你\uFF08好\uFF09"
        assertEquals(listOf("你", "\uFF08好\uFF09"), texts(brackets, align(brackets, times("你" to 0, "好" to 200))))
        val quoted = "say \"hi\" now"
        assertEquals(listOf("say", " \"hi\"", " now"), texts(quoted, align(quoted, times("▁SAY" to 0, "▁HI" to 300, "▁NOW" to 600))))
    }

    @Test
    fun `a punctuation run between spaces joins the word before, or the next one at the start`() {
        val dash = "Yes - no"
        assertEquals(listOf("Yes -", " no"), texts(dash, align(dash, times("▁YES" to 0, "▁NO" to 500))))
        val leading = "- yes"
        assertEquals(listOf("- yes"), texts(leading, align(leading, times("▁YES" to 0))))
    }

    @Test
    fun `thai splits at the token boundaries and keeps its marks`() {
        val text = "สวัสดีครับ"
        val words = align(text, times("สวัส" to 0, "ดี" to 300, "ครับ" to 500))
        assertEquals(listOf("สวัส", "ดี", "ครับ"), texts(text, words))
        assertEquals(listOf(0L, 300L, 500L), words.map { it.startMillis })
    }

    @Test
    fun `korean is one element per space separated run`() {
        val text = "안녕하세요 반갑습니다"
        assertEquals(listOf("안녕하세요", " 반갑습니다"), texts(text, align(text, times("▁안녕" to 0, "하세요" to 200, "▁반갑" to 600, "습니다" to 800))))
    }

    @Test
    fun `times are clamped into the segment and never decrease`() {
        val text = "one two three four"
        // The first token is a reset residue before the segment (P15.3.1: -0.22 s), the third is earlier than the second, the
        // last is after the segment end.
        val words = align(text, times("▁ONE" to 780, "▁TWO" to 1300, "▁THREE" to 1250, "▁FOUR" to 2600), start = 1000, end = 2500)
        assertEquals(listOf(1000L, 1300L, 1300L, 2500L), words.map { it.startMillis })
        assertEquals(listOf(1300L, 1300L, 2500L, 2500L), words.map { it.endMillis })
        words.forEach { assertTrue(it.startMillis in 1000L..2500L && it.endMillis in it.startMillis..2500L) }
    }

    @Test
    fun `an empty text has no words, a text without letters is one element`() {
        assertEquals(emptyList<Word>(), WordTimestamps.align("", times(), 0, 100))
        assertEquals(listOf(Word(0, 400, 900)), WordTimestamps.align("\u3002", times(), 400, 900))
        assertEquals("an end before the start becomes the start", listOf(Word(0, 400, 400)), WordTimestamps.align("?!", times(), 400, 300))
    }

    @Test
    fun `byte tokens are rebuilt and tags are skipped`() {
        val text = "你好 OK"
        val words = align(text, times("<|zh|>" to 0, "<0xE4>" to 100, "<0xBD>" to 100, "<0xA0>" to 100, "好" to 300, "▁O" to 500, "K" to 540))
        assertEquals(listOf("你", "好", " OK"), texts(text, words))
        assertEquals(listOf(100L, 300L, 500L), words.map { it.startMillis })
    }

    @Test
    fun `case and width differences still match`() {
        val text = "\uFF21\uFF22\uFF23\u3000\uFF44\uFF45\uFF46"
        assertEquals(listOf("\uFF21\uFF22\uFF23", "\u3000\uFF44\uFF45\uFF46"), texts(text, align(text, times("▁abc" to 0, "▁DEF" to 300))))
    }

    @Test
    fun `different letters, missing or extra tokens and broken bytes are no words`() {
        assertNull(WordTimestamps.align("hello world", times("▁HELLO" to 0, "▁WORD" to 300), 0, 1000))
        assertNull(WordTimestamps.align("hello world", times("▁HELLO" to 0), 0, 1000))
        assertNull(WordTimestamps.align("hello", times("▁HELLO" to 0, "▁AGAIN" to 300), 0, 1000))
        assertNull(WordTimestamps.align("你", times("<0xE4>" to 0, "<0xBD>" to 0), 0, 1000))
        assertNull(WordTimestamps.align("你a", times("<0xE4>" to 0, "a" to 0), 0, 1000))
    }

    @Test
    fun `the warnings come once per kind and dictation`() {
        val warnings = ArrayList<String>()
        val sink = object : DictationSink {
            override fun partial(text: String, segmentIndex: Int) = Unit
            override fun final(utterance: Utterance) = Unit
            override fun endpoint() = Unit
            override fun voiceActivity(active: Boolean) = Unit
            override fun warning(code: String, message: String) {
                warnings += "$code:$message"
            }
        }
        val timing = WordTiming(sink)
        assertNull(timing.words("a", null, 0, 100))
        assertNull(timing.words("b", null, 0, 100))
        assertNull(timing.words("a", times("▁B" to 0), 0, 100))
        assertNull(timing.words("a", times("▁C" to 0), 0, 100))
        assertEquals(listOf(Word(0, 10, 100)), timing.words("a", times("▁A" to 10), 0, 100))
        assertEquals(
            listOf(
                "${SpeechErrorCodes.FEATURE_UNAVAILABLE}:${WordTimestamps.NO_TIMES_MESSAGE}",
                "${SpeechErrorCodes.FEATURE_UNAVAILABLE}:${WordTimestamps.MISMATCH_MESSAGE}",
            ),
            warnings,
        )
    }

    @Test
    fun `the fed timeline maps fed samples back to the session`() {
        val line = FedTimeline()
        line.add(sessionStart = 1000, length = 500)
        line.add(sessionStart = 1500, length = 500)
        line.add(sessionStart = 2000, length = 300, padding = true)
        line.add(sessionStart = 5000, length = 400)
        assertEquals(1700L, line.fed)
        assertEquals(1000L, line.session(0))
        assertEquals(1700L, line.session(700))
        assertEquals("padding maps to where it was fed", 2000L, line.session(1100))
        assertEquals(5100L, line.session(1400))
        assertEquals("past the end stays on the last piece", 5400L, line.session(9999))
        val mapped = line.toSession(TokenTimes(listOf("a", "b"), longArrayOf(100, 1350)))
        assertEquals(listOf(1100L, 5050L), mapped.starts.toList())
    }

    @Test
    fun `token times shift and concatenate`() {
        val first = TokenTimes(listOf("a"), longArrayOf(10)).shifted(100)
        val joined = TokenTimes.concat(listOf(first, TokenTimes(listOf("b", "c"), longArrayOf(500, 600))))
        assertEquals(listOf("a", "b", "c"), joined.tokens)
        assertEquals(listOf(110L, 500L, 600L), joined.starts.toList())
        assertEquals(0, TokenTimes.concat(emptyList()).tokens.size)
    }
}
