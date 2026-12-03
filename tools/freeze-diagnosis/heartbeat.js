// Freeze probe heartbeat for AutoJs6 (3-Macaw Speech roadmap P15.1).
//
// Appends one CSV line every 10 seconds: wall clock, elapsedRealtime, uptimeMillis, battery, charging, and the state of
// an optional wake word session. Between two lines, the elapsed gap is the real time and the uptime gap is the part of
// it the CPU was awake. A long gap with a short uptime part is deep sleep (normal); a long gap whose uptime part is long
// too means the CPU was awake while this script did not run, that is AutoJs6 was frozen or stuck.
//
// Use: put it on the phone, run it in AutoJs6 while AutoJs6 is in the foreground, then turn the screen off. It stops
// after `hours`, or when a file named `stop` appears in `dir`. Send back `heartbeat.csv` and `heartbeat.meta` from
// `dir`; `freeze_probe.py analyze <csv>` prints the gaps. `wakeKeywords` (empty = off) opens `speech.wake` with them
// (needs the 3-Macaw Speech plugin and a wake word model).
//
// zh-CN: 每 10 秒追加一行: 墙钟, elapsedRealtime, uptimeMillis, 电量, 是否充电, 唤醒会话状态. 两行之间 elapsed 差是真实时间,
// uptime 差是其中 CPU 醒着的部分: 间隔长而 uptime 差短是深度睡眠 (正常); uptime 差也长说明 CPU 醒着而脚本没运行
// (AutoJs6 被冻结或卡住). 在 AutoJs6 处于前台时运行, 然后息屏; 到时自动结束, 或在 dir 下建一个名为 stop 的文件结束.

var CONFIG = { dir: "/sdcard/Download/autojs6-freeze-probe", hours: 8, intervalMillis: 10000, wakeKeywords: [] };

importClass(android.os.SystemClock);

function hostVersion() {
    try {
        return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
    } catch (e) {
        return null;
    }
}

var csv = CONFIG.dir + "/heartbeat.csv";
var stopFile = CONFIG.dir + "/stop";
files.ensureDir(csv);
if (files.exists(stopFile)) files.remove(stopFile);
if (!files.exists(csv)) files.write(csv, "wall,elapsed,uptime,battery,charging,wake,wake_hits\n");
files.write(CONFIG.dir + "/heartbeat.meta", JSON.stringify({
    start: Date.now(),
    pid: android.os.Process.myPid(),
    hours: CONFIG.hours,
    intervalMillis: CONFIG.intervalMillis,
    wakeKeywords: CONFIG.wakeKeywords.length,
    model: device.model,
    sdk: device.sdkInt,
    autojs: hostVersion(),
}) + "\n");

var endAt = Date.now() + CONFIG.hours * 3600000;
var wake = { state: "off", hits: 0, session: null };

function line() {
    return [Date.now(), SystemClock.elapsedRealtime(), SystemClock.uptimeMillis(), device.getBattery(),
        device.isCharging() ? 1 : 0, wake.state, wake.hits].join(",") + "\n";
}

if (CONFIG.wakeKeywords.length) {
    try {
        wake.session = speech.wake(CONFIG.wakeKeywords);
        wake.state = "starting";
        wake.session.on("ready", function () { wake.state = "ready"; });
        wake.session.on("wake", function () { wake.hits++; });
        wake.session.on("warning", function (e) { wake.state = "warning-" + e.code; });
        wake.session.on("error", function (e) { wake.state = "error-" + e.code; });
        wake.session.on("end", function (e) { wake.state = "end-" + e.reason; });
    } catch (e) {
        wake.state = "failed-" + (e.code || "unknown");
    }
}

files.append(csv, line());
var timer = setInterval(function () {
    files.append(csv, line());
    if (files.exists(stopFile) || Date.now() >= endAt) {
        clearInterval(timer);
        if (wake.session && wake.session.isActive()) wake.session.stop();
        files.write(CONFIG.dir + "/heartbeat.done", String(Date.now()) + "\n");
        setTimeout(function () { exit(); }, 1000);
    }
}, CONFIG.intervalMillis);
