package io.github.supermonster003.autojs6.plugin.three.macaw.speech.resident

import android.os.IBinder
import android.os.RemoteException
import android.util.Log

/**
 * The pause of the resident wake word by scripts (roadmap P15.4.3, D277): `speech.resident.pause()` adds the token of the
 * script ([set] with paused true), `resume()` removes it, and the resident wake word records only while no token holds a
 * pause. A token whose process dies is removed (`linkToDeath`); AutoJs6 also clears the token of a script that ends. Kept
 * in memory only: the switch and the preferences stay as they are, and a new plugin process starts unpaused. A pause
 * while the resident wake word is off is kept, so it starts paused.
 * zh-CN: 脚本对常驻唤醒的暂停 (路线图 P15.4.3, D277): `speech.resident.pause()` 加入脚本的令牌 ([set] 传 paused true), `resume()` 移除它,
 * 只有没有任何令牌持有暂停时常驻唤醒才录音. 令牌所在进程死亡时自动移除 (`linkToDeath`); 脚本结束时 AutoJs6 也会清除它的令牌. 只保存在内存中: 开关与
 * 偏好保持原样, 插件进程重启后不再暂停. 常驻唤醒关闭期间的暂停会被保留, 打开后即处于暂停状态.
 */
internal object ResidentPause {
    private const val TAG = "MacawResident"
    private val holders = HashMap<IBinder, IBinder.DeathRecipient>()

    /** Any token holds a pause; any thread. zh-CN: 有令牌持有暂停; 任意线程. */
    val paused: Boolean get() = synchronized(this) { holders.isNotEmpty() }

    /**
     * [holder] holds a pause ([paused]) or gives it up; a running resident wake word follows at once (it stops or starts
     * recording before this returns, within 3 s). Answers whether the resident wake word is paused now.
     * zh-CN: [holder] 持有 ([paused]) 或放弃暂停; 运行中的常驻唤醒立即跟随 (在返回前停止或开始录音, 至多 3 秒). 应答此刻常驻唤醒是否处于暂停.
     */
    fun set(holder: IBinder, paused: Boolean): Boolean {
        val changed = synchronized(this) {
            val before = holders.isNotEmpty()
            if (paused) {
                if (holder !in holders) {
                    val recipient = IBinder.DeathRecipient { died(holder) }
                    try {
                        holder.linkToDeath(recipient, 0)
                        holders[holder] = recipient
                    } catch (_: RemoteException) {
                        // The script's process is gone already: its pause ends at once.
                    }
                }
            } else {
                holders.remove(holder)?.let { runCatching { holder.unlinkToDeath(it, 0) } }
            }
            before != holders.isNotEmpty()
        }
        if (changed) follow()
        return this.paused
    }

    /** Device tests: no token holds a pause. zh-CN: 设备测试: 清除全部令牌. */
    internal fun clear() {
        val changed = synchronized(this) {
            val before = holders.isNotEmpty()
            holders.forEach { (holder, recipient) -> runCatching { holder.unlinkToDeath(recipient, 0) } }
            holders.clear()
            before
        }
        if (changed) follow()
    }

    private fun died(holder: IBinder) {
        val changed = synchronized(this) { holders.remove(holder) != null && holders.isEmpty() }
        if (changed) {
            Log.i(TAG, "A script that paused the resident wake word is gone")
            follow()
        }
    }

    private fun follow() {
        Log.i(TAG, if (paused) "Resident wake word paused by a script" else "Resident wake word no longer paused by scripts")
        onMainThread { ResidentWakeService.running?.followPause() }
    }
}
