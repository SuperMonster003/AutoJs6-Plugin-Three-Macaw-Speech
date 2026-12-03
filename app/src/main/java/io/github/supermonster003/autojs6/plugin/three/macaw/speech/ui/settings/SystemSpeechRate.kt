package io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.settings

import android.content.ContentResolver
import android.provider.Settings

/**
 * Roadmap P15.6.2 (D290 - D293): the system's default speech rate, shown on the settings screen as it is. The system
 * engine still reads at the rate of each request (D35, unchanged): an app that reads aloud through the system without a
 * rate of its own gets this one, so anything but 1.0x makes such an app read faster or slower than the tryout screen.
 * zh-CN: 路线图 P15.6.2 (D290 - D293): 系统默认朗读语速, 在设置页如实显示. 系统引擎仍按每个请求的语速朗读 (D35, 不变): 经系统朗读且没有自设语速的应用
 * 得到的就是它, 所以它不是 1.0 倍时这类应用读得比试听试说页快或慢.
 */
internal object SystemSpeechRate {

    /**
     * `TextToSpeech.Engine.DEFAULT_RATE`: 1.0x, also the rate of a system that never stored one.
     * zh-CN: `TextToSpeech.Engine.DEFAULT_RATE`: 1.0 倍, 系统从未保存过语速时也是它.
     */
    const val NORMAL = 100

    enum class Tone { NORMAL, FASTER, SLOWER, UNKNOWN }

    /**
     * D291: `Settings.Secure.TTS_DEFAULT_RATE` as the system's speech service reads it; null when it cannot be read.
     * zh-CN: D291: 按系统语音服务的取法读 `Settings.Secure.TTS_DEFAULT_RATE`; 读不到时为 null.
     */
    fun read(resolver: ContentResolver): Int? =
        runCatching { Settings.Secure.getString(resolver, Settings.Secure.TTS_DEFAULT_RATE) }.fold(onSuccess = ::parse, onFailure = { null })

    /**
     * D291: a missing value is the framework default (1.0x); a value that is not a positive whole number is unknown.
     * zh-CN: D291: 没有保存值即框架默认值 (1.0 倍); 不是正整数的值算读不到.
     */
    fun parse(raw: String?): Int? = if (raw == null) NORMAL else raw.trim().toIntOrNull()?.takeIf { it > 0 }

    fun tone(rate: Int?): Tone = when {
        rate == null -> Tone.UNKNOWN
        rate > NORMAL -> Tone.FASTER
        rate < NORMAL -> Tone.SLOWER
        else -> Tone.NORMAL
    }

    /**
     * Whether the settings screen marks the rate: only a known rate other than 1.0x.
     * zh-CN: 设置页是否醒目提示: 只在读到的语速不是 1.0 倍时.
     */
    fun warns(rate: Int?): Boolean = tone(rate).let { it == Tone.FASTER || it == Tone.SLOWER }

    /** The rate as a multiple of the normal rate. zh-CN: 语速相对正常语速的倍数. */
    fun multiple(rate: Int): Float = rate / NORMAL.toFloat()

    /**
     * D293: the decimals that show the rate exactly, one for whole tenths (1.0x, 2.0x) and two otherwise (1.28x, 0.75x).
     * Stock Android steps by tenths, other systems store any whole number. Rates beyond the engine's 0.25x - 4x are shown
     * as stored.
     * zh-CN: D293: 能如实显示语速的小数位数, 整十分之一用一位 (1.0 倍, 2.0 倍), 其余用两位 (1.28 倍, 0.75 倍). 原生 Android 以十分之一为步长,
     * 其他系统可能保存任意整数. 超出引擎 0.25 - 4 倍范围的语速也按保存值显示.
     */
    fun decimals(rate: Int): Int = if (rate % 10 == 0) 1 else 2
}
