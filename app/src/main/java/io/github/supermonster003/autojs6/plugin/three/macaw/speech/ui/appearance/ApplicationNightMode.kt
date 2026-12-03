package io.github.supermonster003.autojs6.plugin.three.macaw.speech.ui.appearance

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.autojs.plugin.common.api.AutoJs6HostSettingsContract as C

/**
 * The night mode handed to the system on API 31+ (3-Stone AI roadmap D224): the system keeps it per package and draws
 * the starting window of the next cold start with it, so the splash screen looks like the screens instead of the system.
 * zh-CN: API 31 及以上交给系统的夜间模式 (3-Stone AI 路线图 D224): 系统按包名保存, 下一次冷启动的启动画面按它绘制, 因此与插件界面而不是系统一致.
 */
internal object ApplicationNightModePolicy {
    /**
     * A [UiModeManager] `MODE_NIGHT_*` value, or null to keep the recorded one: following AutoJs6 while its appearance
     * is not known ([host] null) must not reset the recorded one to the system's unless AutoJs6 is gone for good. An
     * AutoJs6 that follows the system is recorded as automatic (Splash Q4): a recorded dark or light would hide the
     * system's night mode from the next process.
     * zh-CN: [UiModeManager] 的 `MODE_NIGHT_*` 值, null 表示保留已记录的值: 跟随 AutoJs6 而其外观未知 ([host] 为 null) 时,
     * 除非 AutoJs6 确定不在, 否则不能把已记录的值改回系统的. 跟随系统的 AutoJs6 记为自动 (Splash Q4): 记成深色或浅色会让下一个进程看不到系统的夜间模式.
     */
    fun mode(darkMode: String, host: HostAppearance?, hostAbsent: Boolean): Int? = when (darkMode) {
        AppearancePreferences.DARK -> UiModeManager.MODE_NIGHT_YES
        AppearancePreferences.LIGHT -> UiModeManager.MODE_NIGHT_NO
        AppearancePreferences.FOLLOW_SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
        else -> when {
            host == null -> if (hostAbsent) UiModeManager.MODE_NIGHT_AUTO else null
            host.followsSystem -> UiModeManager.MODE_NIGHT_AUTO
            host.dark -> UiModeManager.MODE_NIGHT_YES
            else -> UiModeManager.MODE_NIGHT_NO
        }
    }
}

internal object ApplicationNightModeSync {
    @Volatile
    private var applied: Int? = null

    /** The mode last handed to the system by this process. zh-CN: 本进程最近一次交给系统的模式. */
    internal val appliedForTest: Int? get() = applied

    /**
     * Records the night mode of the screens with the system, once per process and on every change: an unchanged mode is
     * not sent again, a changed one makes the system relaunch the screens like any other night mode change.
     * zh-CN: 把界面的夜间模式记到系统, 每个进程一次, 之后只在变化时: 未变化的不再发送, 变化时系统像其他夜间模式变化一样重建界面.
     */
    fun sync(context: Context) {
        val mode = mode(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || mode == null || mode == applied) return
        val manager = context.getSystemService(UiModeManager::class.java) ?: return
        runCatching { manager.setApplicationNightMode(mode) }.onSuccess { applied = mode }
    }

    /**
     * Whether [sync] would record another mode. A process started under a recorded mode sees that mode as the system's,
     * so choosing to follow the system looks like no change until the new mode is recorded.
     * zh-CN: [sync] 是否会改变记录. 在已记录的模式下启动的进程把该模式当成系统的, 因此改为跟随系统时, 在记录改变之前看起来没有变化.
     */
    fun pending(context: Context): Boolean = mode(context).let { it != null && it != applied }

    private fun mode(context: Context): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val darkMode = AppearancePreferences.read(context).darkMode
        val host = HostAppearanceReader.cached(context)
        val hostAbsent = darkMode == AppearancePreferences.FOLLOW_HOST && host == null && hostAbsent(context)
        return ApplicationNightModePolicy.mode(darkMode, host, hostAbsent)
    }

    /** AutoJs6 is not installed or is disabled; any other failure counts as present. zh-CN: 未装或停用 AutoJs6; 其他失败一律视为在. */
    private fun hostAbsent(context: Context): Boolean = try {
        !context.packageManager.getApplicationInfo(C.HOST_PACKAGE_NAME, 0).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        true
    } catch (_: RuntimeException) {
        false
    }
}
