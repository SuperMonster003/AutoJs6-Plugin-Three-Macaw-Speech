package io.github.supermonster003.autojs6.plugin.three.macaw.speech

import android.os.Bundle
import android.os.Parcel
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.SpeechDevice.SENSE_VOICE
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.SpeechDevice.STREAMING
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.FileTranscript
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.Utterance
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.Word
import io.github.supermonster003.autojs6.plugin.three.macaw.speech.service.SpeechBundles
import org.autojs.plugin.speech.api.SpeechContract
import org.autojs.plugin.speech.api.SpeechErrorCodes
import org.autojs.plugin.speech.api.SpeechLimits
import org.autojs.plugin.speech.api.SpeechOptionKeys
import org.autojs.plugin.speech.api.SpeechResultKeys
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.TimeUnit

/**
 * Word timestamps on a device (roadmap P15.3.4, D256 - D262): the Bundle arrays through a Parcel, then the test
 * recordings with the streaming zh-en model and SenseVoice through `recognizeFile` and an external `listen` session.
 * Every segment's elements start at offset 0 and increase (so their texts joined are the segment text), their starts
 * never decrease and stay within the segment (the pre-roll of P13 may put a token before the segment; the plugin clamps
 * it, so the bounds are exact), each end is the next start and the last the segment end; the texts are those without
 * the option (the CER of `asr-baseline.md` unchanged).
 * zh-CN: 设备上的字词时间戳 (路线图 P15.3.4, D256 - D262): Bundle 数组经 Parcel 往返, 再用流式中英模型与 SenseVoice 经 `recognizeFile` 与
 * 外部 `listen` 会话识别测试录音. 每段的元素从下标 0 开始且递增 (因此拼起来就是段文字), 起点单调不减且在段内 (P13 的预滚可能让 token 早于段起点,
 * 插件会钳位, 所以边界是精确的), 每个终点等于下一个起点, 最后一个等于段终点; 文字与不传选项时相同 (`asr-baseline.md` 的字错率不变).
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class WordTimestampsDeviceTest {

    private fun models() = assumeTrue("install the models first (SpeechModelSetupDeviceTest, -e macawModels true)", SpeechDevice.installed(STREAMING) && SpeechDevice.installed(SENSE_VOICE))

    private fun roundTrip(bundle: Bundle): Bundle {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeBundle(bundle)
            parcel.setDataPosition(0)
            requireNotNull(parcel.readBundle(javaClass.classLoader))
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun test0BundleArraysSurviveAParcel() {
        val words = listOf(Word(0, 120, 480), Word(5, 480, 900), Word(11, 900, 1300))
        val final = roundTrip(SpeechBundles.utterance(Utterance("Hello, big world", 2, 100, 1300, words = words)))
        assertEquals("Hello, big world", final.getString(SpeechResultKeys.TEXT))
        assertArrayEquals(intArrayOf(0, 5, 11), final.getIntArray(SpeechResultKeys.WORD_OFFSETS))
        assertArrayEquals(longArrayOf(120, 480, 900), final.getLongArray(SpeechResultKeys.WORD_STARTS))
        assertArrayEquals(longArrayOf(480, 900, 1300), final.getLongArray(SpeechResultKeys.WORD_ENDS))

        val plain = roundTrip(SpeechBundles.utterance(Utterance("Hello", 0, 0, 500)))
        listOf(SpeechResultKeys.WORD_OFFSETS, SpeechResultKeys.WORD_STARTS, SpeechResultKeys.WORD_ENDS).forEach { assertFalse("no $it without words", plain.containsKey(it)) }
        val empty = roundTrip(SpeechBundles.utterance(Utterance("Hello", 0, 0, 500, words = emptyList())))
        assertFalse("no arrays for an empty words list", empty.containsKey(SpeechResultKeys.WORD_OFFSETS))

        val transcript = roundTrip(SpeechBundles.transcript(FileTranscript("Hello, big world", listOf(Utterance("Hello, big world", 0, 100, 1300, words = words)), "en", 1500, "asr.m", emptyList())))
        @Suppress("DEPRECATION")
        val segment = transcript.getParcelableArrayList<Bundle>(SpeechResultKeys.SEGMENTS)!!.single()
        assertArrayEquals(intArrayOf(0, 5, 11), segment.getIntArray(SpeechResultKeys.WORD_OFFSETS))
        assertArrayEquals(longArrayOf(480, 900, 1300), segment.getLongArray(SpeechResultKeys.WORD_ENDS))
    }

    @Test
    fun test1WordsGoFirstWhenAnAnswerIsTooLarge() {
        // 600 segments of about 40 characters with one element per character: about 150 KB without the words, about
        // 600 KB with them (MAX_EVENT_BYTES is 256 KB).
        val segments = List(600) { index ->
            val text = "w$index " + "x".repeat(32)
            Utterance(text, index, index * 1000L, index * 1000L + 900, words = text.indices.map { Word(it, index * 1000L + it, index * 1000L + it + 1) })
        }
        val result = FileTranscript(segments.joinToString(" ") { it.text }.take(1000), segments, "en", 600_000, "asr.m", emptyList())
        val answer = SpeechBundles.transcript(result)
        assertTrue(SpeechBundles.parcelSize(answer) <= SpeechLimits.MAX_EVENT_BYTES)
        @Suppress("DEPRECATION")
        val kept = answer.getParcelableArrayList<Bundle>(SpeechResultKeys.SEGMENTS)!!
        assertEquals(segments.size, kept.size)
        assertTrue("segment texts kept", kept.all { it.getString(SpeechResultKeys.TEXT).orEmpty().isNotEmpty() })
        assertTrue("words dropped", kept.none { it.containsKey(SpeechResultKeys.WORD_OFFSETS) })
        @Suppress("DEPRECATION")
        val warnings = answer.getParcelableArrayList<Bundle>(SpeechResultKeys.WARNINGS)!!
        assertEquals(listOf(SpeechErrorCodes.LIMIT_EXCEEDED), warnings.map { it.getString(SpeechContract.KEY_ERROR_CODE) })
        assertTrue(warnings.single().getString(SpeechContract.KEY_ERROR_MESSAGE)!!.startsWith("Word timestamps were left out"))
    }

    /** The checks of P15.3.4 for one segment or final; the number of elements. zh-CN: 对一段或一个 final 做 P15.3.4 的核对; 返回元素数. */
    private fun check(where: String, segment: Bundle): Int {
        val text = segment.getString(SpeechResultKeys.TEXT).orEmpty()
        val start = segment.getLong(SpeechResultKeys.START_MILLIS)
        val end = segment.getLong(SpeechResultKeys.END_MILLIS)
        val offsets = segment.getIntArray(SpeechResultKeys.WORD_OFFSETS)
        val starts = segment.getLongArray(SpeechResultKeys.WORD_STARTS)
        val ends = segment.getLongArray(SpeechResultKeys.WORD_ENDS)
        if (text.isEmpty()) {
            assertNull("$where: no words for an empty text", offsets)
            return 0
        }
        assertTrue("$where: words for [$text]", offsets != null && starts != null && ends != null)
        offsets!!
        starts!!
        ends!!
        assertTrue("$where: elements", offsets.isNotEmpty() && offsets.size == starts.size && offsets.size == ends.size)
        assertEquals("$where: the first element starts the text", 0, offsets[0])
        for (i in 1 until offsets.size) assertTrue("$where: offsets increase ${offsets.toList()}", offsets[i] > offsets[i - 1] && offsets[i] < text.length)
        for (i in starts.indices) {
            assertTrue("$where: element $i of [$text] at ${starts[i]} - ${ends[i]} outside $start - $end", starts[i] >= start && ends[i] <= end && starts[i] <= ends[i])
            if (i > 0) assertTrue("$where: never decreasing ${starts.toList()}", starts[i] >= starts[i - 1])
            assertEquals("$where: the end is the next start", if (i + 1 < starts.size) starts[i + 1] else end, ends[i])
        }
        if (offsets.size >= 4) {
            // The times spread over the segment, not piled up at one clamp.
            assertTrue("$where: starts ${starts.toList()} within $start - $end", starts.last() - starts.first() >= (end - start) * 2 / 5)
        }
        val elements = offsets.indices.map { text.substring(offsets[it], offsets.getOrNull(it + 1) ?: text.length) }
        assertEquals(text, elements.joinToString(""))
        SpeechDevice.log("words $where n=${offsets.size} segment=$start-$end first=${starts.first() - start} elements=${elements.take(8).joinToString("|")}")
        return offsets.size
    }

    /**
     * D258 for Chinese and English: one element per ideograph, and one per run of other letters and digits that follows
     * white space or an ideograph.
     * zh-CN: D258 的中英文情形: 每个汉字一个元素, 其余字母数字在空白或汉字之后开始新的一串时一个元素.
     */
    private fun expectedElements(text: String): Int {
        var count = 0
        var lastHan: Boolean? = null
        var gap = false
        var index = 0
        while (index < text.length) {
            val code = text.codePointAt(index)
            when {
                Character.isWhitespace(code) || Character.isSpaceChar(code) -> gap = true
                Character.UnicodeScript.of(code) == Character.UnicodeScript.HAN -> {
                    count++
                    lastHan = true
                    gap = false
                }
                Character.isLetterOrDigit(code) -> {
                    if (lastHan != false || gap) count++
                    lastHan = false
                    gap = false
                }
            }
            index += Character.charCount(code)
        }
        // A text without letters or digits is one element (D258).
        return maxOf(count, 1)
    }

    @Test
    fun test2RecognizeFileGivesWordsWithTheSameText() {
        models()
        listOf(STREAMING, SENSE_VOICE).forEach { id ->
            listOf("en", "zh", "mixed-zh-en").forEach { name ->
                val file = SpeechDevice.asset("test-audio/$name.wav")
                fun run(timestamps: Boolean) = SpeechDevice.recognize(file, SpeechDevice.request {
                    putString(SpeechOptionKeys.MODEL, id)
                    if (timestamps) putBoolean(SpeechOptionKeys.TIMESTAMPS, true)
                })
                val plain = run(false)
                val timed = run(true)
                assertNull(timed.getString(SpeechContract.KEY_ERROR_MESSAGE), timed.getString(SpeechContract.KEY_ERROR_CODE))
                val text = timed.getString(SpeechResultKeys.TEXT).orEmpty()
                assertEquals("$id $name: the option does not change the text", plain.getString(SpeechResultKeys.TEXT), text)
                @Suppress("DEPRECATION")
                val warnings = timed.getParcelableArrayList<Bundle>(SpeechResultKeys.WARNINGS).orEmpty()
                assertTrue("$id $name: no warning ${warnings.map { it.getString(SpeechContract.KEY_ERROR_MESSAGE) }}", warnings.isEmpty())
                @Suppress("DEPRECATION")
                val segments = timed.getParcelableArrayList<Bundle>(SpeechResultKeys.SEGMENTS).orEmpty()
                @Suppress("DEPRECATION")
                val plainSegments = plain.getParcelableArrayList<Bundle>(SpeechResultKeys.SEGMENTS).orEmpty()
                assertEquals(plainSegments.map { it.getString(SpeechResultKeys.TEXT) }, segments.map { it.getString(SpeechResultKeys.TEXT) })
                assertTrue("$id $name: no arrays without the option", plainSegments.none { it.containsKey(SpeechResultKeys.WORD_OFFSETS) })
                assertTrue(segments.isNotEmpty())
                segments.forEachIndexed { index, segment ->
                    val count = check("file $id $name #$index", segment)
                    assertEquals("$id $name #$index: D258 elements of [${segment.getString(SpeechResultKeys.TEXT)}]", expectedElements(segment.getString(SpeechResultKeys.TEXT).orEmpty()), count)
                }
                val cer = if (name == "en") SpeechDevice.cer(SpeechDevice.EN_REFERENCE, text) else null
                SpeechDevice.log("words file model=$id file=$name segments=${segments.size} cer=${cer?.let { "%.3f".format(it) }} text=$text")
            }
        }
    }

    @Test
    fun test3ListenFinalsCarryWords() {
        models()
        listOf(STREAMING, SENSE_VOICE).forEach { id ->
            listOf("en", "zh").forEach { name ->
                val samples = SpeechDevice.samples("test-audio/$name.wav")
                val events = SpeechDevice.Events()
                val session = SpeechDevice.plugin.openSession(SpeechDevice.request {
                    putString(SpeechOptionKeys.MODEL, id)
                    putString(SpeechOptionKeys.SOURCE, SpeechContract.SOURCE_EXTERNAL)
                    putLong(SpeechOptionKeys.TIMEOUT_MILLIS, 0)
                    putBoolean(SpeechOptionKeys.TIMESTAMPS, true)
                }, events)
                assertTrue("$id: no ready", events.ready.await(120, TimeUnit.SECONDS))
                // Real-time pace, as a microphone would deliver it; then 1.5 s of silence so the last utterance closes on its own.
                val audio = samples + FloatArray(24_000)
                val started = SystemClock.elapsedRealtimeNanos()
                var offset = 0
                while (offset < audio.size) {
                    val end = minOf(audio.size, offset + 320)
                    session.feed(SpeechDevice.pcm16(audio, offset, end))
                    offset = end
                    val wait = (started + offset * 1_000_000_000L / 16_000 - SystemClock.elapsedRealtimeNanos()) / 1_000_000
                    if (wait > 0) SystemClock.sleep(wait)
                }
                session.finish()
                assertTrue("$id $name: no end", events.awaitEnd(60))
                val finals = synchronized(events.bundles) { events.bundles.filter { it.first == "final" }.mapNotNull { it.second } }
                assertTrue("$id $name: finals", finals.isNotEmpty())
                assertTrue("$id $name: no warning", events.types().none { it == "warning" || it == "error" })
                finals.forEachIndexed { index, final -> check("listen $id $name #$index", final) }
                synchronized(events.bundles) { events.bundles.filter { it.first == "partial" } }.forEach { (_, partial) ->
                    assertFalse("no words on partials", partial?.containsKey(SpeechResultKeys.WORD_OFFSETS) ?: false)
                }
                SpeechDevice.log("words listen model=$id file=$name finals=${finals.size} text=${events.end()?.getString(SpeechResultKeys.TEXT)}")
            }
        }
    }
}
