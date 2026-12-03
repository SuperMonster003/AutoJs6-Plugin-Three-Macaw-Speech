"""Device evidence of roadmap P15.5.1 for 3-Macaw Speech: the 1.7.0 additions as the Node and the Bun runtime see them.

Usage: py -3 .python/device_runtime_speech.py SERIAL [--runtimes node,bun]

One script per runtime (the speech facade of both is the same source, `tools/host-client/sync-speech.mjs --check` of the
Bun checkout) runs through RunIntentActivity and prints `AJ6SPEECH key=json` console lines (GlobalConsole logcat; not
usable on OPD2413, which drops console lines). It checks:

- recognize.timestamps: `speech.recognize(zh.wav, { model: STREAMING, timestamps: true })` gives every segment `words`
  ({ text, startMillis, endMillis }) whose texts joined are the segment text, with starts that never decrease inside the
  segment and the last end at the segment end; the text equals the one without the option, which has no `words` (P15.3,
  D256 - D262).
- listen.timestamps: an external `listen` session with `timestamps: true`, fed the same recording, gives `final` events
  with `words`.
- resident / wake: `speech.resident` has no `pause`, `resume` or `paused` and a wake session has no `pause` or `resume`
  (the call is a TypeError), as the documentation of Q202 (a) / D277 says: they exist in Rhino only.
- microphone.busy: a microphone `listen` session hears `MICROPHONE_BUSY` (a warning or an error, with the code kept) when
  another app starts recording: the script prints `AJ6SPEECH rival=...` once the session is ready and this driver starts
  the `RivalRecorderActivity` of the test APK (P15.4.1) for 6 s.

Needs: AutoJs6 with speech contract 3 (6.8.1 builds), 3-Macaw Speech 1.7.0 with its test APK, both holding
RECORD_AUDIO (granted here with `pm grant`), the models STREAMING and KWS installed (SpeechModelSetupDeviceTest with
`-e macawModels true -e macawModelIds <ids>`), the Node runtime and / or the Bun runtime. A Bun run grants the host
capability `speech.control` with a host script and restores its previous value afterwards. Pushed files are removed.

zh-CN: 路线图 P15.5.1 的设备证据: Node 与 Bun 运行时看到的 1.7.0 新增项. 每个运行时一个脚本经 RunIntentActivity 运行, 输出
`AJ6SPEECH key=json` 控制台行. 核对: 文件识别的 `words` 时间戳, 外部 listen 会话 `final` 事件的 `words`, `speech.resident` 与唤醒会话没有
pause / resume / paused (Q202 (a) / D277, 只在 Rhino 提供, 调用即 TypeError), 以及另一应用开始录音时麦克风会话收到 `MICROPHONE_BUSY`
(脚本在会话就绪后输出 `AJ6SPEECH rival=...`, 本脚本随即启动测试 APK 的 `RivalRecorderActivity` 录音 6 秒). Bun 运行前经宿主脚本打开
`speech.control`, 结束后还原. 推送的文件运行后删除.
"""
import argparse
import base64
import json
import pathlib
import re
import subprocess
import sys
import threading
import time
import uuid

ROOT = pathlib.Path(__file__).resolve().parent.parent
HOST = "org.autojs.autojs6"
PLUGIN = "io.github.supermonster003.autojs6.plugin.three.macaw.speech"
TEST = PLUGIN + ".test"
RIVAL = PLUGIN + ".RivalRecorderActivity"
NODE = "io.github.supermonster003.autojs6.plugin.nodejs"
BUN = "io.github.supermonster003.autojs6.plugin.bun.runtime"
RUN_ACTIVITY = "org.autojs.autojs.external.open.RunIntentActivity"
DEVICE_DIR = "/sdcard/Download/aj6-macaw-runtime-speech"
RECORDING = ROOT / "app" / "src" / "androidTest" / "assets" / "test-audio" / "zh.wav"
PREFIX = re.compile(r"^\d\d:\d\d:\d\d\.\d{3}/[A-Z]: ")
LINE = re.compile(r"^AJ6SPEECH ([\w.]+)=(.*)$")

# The checks, shared by both runtimes: `speech`, `recording`, `SHARED` and `log` come from the runtime's prologue.
BODY = r"""
const STREAMING = "asr.zipformer-streaming.zh-en.2023-02-20.int8";
const KWS = "kws.zipformer.zh-en.2025-12-20";
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const describe = error => ({ name: error && error.name, code: error && error.code, message: String(error && error.message || error).slice(0, 200) });
const until = async (test, ms) => { const end = Date.now() + ms; while (!test() && Date.now() < end) await sleep(100); return test(); };
const wordsOk = segment => {
  const words = segment.words;
  if (!Array.isArray(words) || words.length === 0) return false;
  if (words.map(word => word.text).join("") !== segment.text) return false;
  let last = segment.startMillis;
  for (const word of words) {
    if (!(word.startMillis >= last && word.startMillis <= word.endMillis && word.endMillis <= segment.endMillis)) return false;
    last = word.startMillis;
  }
  return words[words.length - 1].endMillis === segment.endMillis;
};

async function checks() {
  const caps = await speech.capabilities();
  log("capabilities", { version: caps.versionName, contract: caps.contractVersion, microphone: caps.microphoneGranted,
    features: caps.features.filter(feature => /timestamp|pause|yield|resident|busy/i.test(feature)) });

  try {
    const plain = await speech.recognize(SHARED + "/zh.wav", { model: STREAMING });
    const timed = await speech.recognize(SHARED + "/zh.wav", { model: STREAMING, timestamps: true });
    log("recognize.timestamps", {
      ok: timed.segments.length > 0 && timed.segments.every(wordsOk) && timed.text === plain.text && !plain.segments.some(segment => "words" in segment),
      segments: timed.segments.length, words: timed.segments.reduce((sum, segment) => sum + (segment.words || []).length, 0),
      sameText: timed.text === plain.text, plainHasWords: plain.segments.some(segment => "words" in segment),
      firstSegment: timed.segments[0] && { start: timed.segments[0].startMillis, end: timed.segments[0].endMillis, words: (timed.segments[0].words || []).slice(0, 3) },
      warnings: timed.warnings.map(warning => warning.code) });
  } catch (error) { log("recognize.timestamps", { ok: false, error: describe(error) }); }

  try {
    const pcm = recording().subarray(44);
    const session = await speech.listen({ source: "external", model: STREAMING, timestamps: true });
    const finals = [], warnings = [];
    let ready = false, partials = 0;
    session.on("ready", () => { ready = true; });
    session.on("partial", () => { partials++; });
    session.on("final", event => finals.push(event));
    session.on("warning", warning => warnings.push(warning.code));
    session.on("error", error => log("listen.error", describe(error)));
    const ended = new Promise(resolve => session.once("end", resolve));
    await until(() => ready || session.isEnded, 10000);
    // Real time pace (100 ms pieces) and 1.5 s of silence, so the endpoint closes the utterance before stop.
    const silence = new Uint8Array(48000);
    const audio = Buffer.concat([pcm, Buffer.from(silence)]);
    for (let offset = 0; offset < audio.length; offset += 3200) {
      await session.feed(audio.subarray(offset, Math.min(audio.length, offset + 3200)));
      await sleep(20);
    }
    await until(() => finals.length > 0, 5000);
    await session.stop();
    const end = await ended;
    const withWords = finals.filter(wordsOk);
    log("listen.timestamps", { ok: finals.length > 0 && withWords.length === finals.length, ready, partials, finals: finals.length, withWords: withWords.length,
      warnings, reason: end && end.reason, fed: audio.length, first: finals[0] && { text: finals[0].text, start: finals[0].startMillis, end: finals[0].endMillis, words: (finals[0].words || []).slice(0, 3) } });
  } catch (error) { log("listen.timestamps", { ok: false, error: describe(error) }); }

  const resident = speech.resident;
  let residentCall = "no error";
  try { resident.pause(); } catch (error) { residentCall = error.name + ": " + error.message; }
  const enabled = typeof resident.enabled;
  log("resident", { ok: typeof resident.pause === "undefined" && typeof resident.resume === "undefined" && typeof resident.paused === "undefined" && /^TypeError/.test(residentCall),
    pause: typeof resident.pause, resume: typeof resident.resume, paused: typeof resident.paused, frozen: Object.isFrozen(resident),
    members: Object.keys(resident).sort(), call: residentCall, enabled });

  try {
    const wake = await speech.wake(["女儿"], { model: KWS });
    let ready = false;
    wake.on("ready", () => { ready = true; });
    wake.on("error", error => log("wake.error", describe(error)));
    await until(() => ready || wake.isEnded, 8000);
    let wakeCall = "no error";
    try { wake.pause(); } catch (error) { wakeCall = error.name + ": " + error.message; }
    log("wake", { ok: typeof wake.pause === "undefined" && typeof wake.resume === "undefined" && /^TypeError/.test(wakeCall),
      ready, state: wake.state, pause: typeof wake.pause, resume: typeof wake.resume, frozen: Object.isFrozen(wake), call: wakeCall });
    const wakeEnded = new Promise(resolve => wake.once("end", resolve));
    await wake.stop();
    await Promise.race([wakeEnded, sleep(5000)]);
    await sleep(1500);
  } catch (error) { log("wake", { ok: false, error: describe(error) }); }

  try {
    const mic = await speech.listen({ source: "mic", model: STREAMING, timeoutMillis: 0 });
    const problems = [];
    let ready = false;
    mic.on("ready", () => { ready = true; });
    mic.on("warning", warning => problems.push({ event: "warning", code: warning.code, message: String(warning.message).slice(0, 160) }));
    mic.on("error", error => problems.push({ event: "error", name: error.name, code: error.code, message: String(error.message).slice(0, 160) }));
    const ended = new Promise(resolve => mic.once("end", resolve));
    await until(() => ready || mic.isEnded, 10000);
    log("rival", { ready, state: mic.state });
    const busy = () => problems.some(problem => problem.code === "MICROPHONE_BUSY");
    await until(busy, 15000);
    if (!mic.isEnded) await mic.stop();
    const end = await Promise.race([ended, sleep(5000)]);
    log("microphone.busy", { ok: busy(), problems, reason: end && end.reason });
  } catch (error) { log("microphone.busy", { ok: false, error: describe(error) }); }
}
"""

NODE_MAIN = '''"nodejs";
const speech = require("speech");
const fs = require("fs");
// The project runs from a copy in the runtime's sandbox: fs reads the copy, the host reads the shared directory.
const recording = () => fs.readFileSync(__dirname + "/zh.wav");
const SHARED = "/sdcard/Download/aj6-macaw-runtime-speech";
const log = (key, value) => console.log("AJ6SPEECH " + key + "=" + JSON.stringify(value));
''' + BODY + '''
checks().catch(error => log("fatal", String(error && error.stack || error).slice(0, 600)))
  .finally(() => { log("done", "node"); setTimeout(() => process.exit(0), 500); });
'''

BUN_MAIN = '''"bun";
// The Bun process cannot read shared storage (EACCES): the recording comes inline for the external session.
const recording = () => Buffer.from(AJ6_RECORDING, "base64");
const SHARED = "%s";
const log = (key, value) => console.log("AJ6SPEECH " + key + "=" + JSON.stringify(value));
let speech, host;
try {
  const { createHostClient } = await import(process.env.AUTOJS6_HOST_CLIENT_MODULE);
  host = await createHostClient();
  speech = host.speech;
''' % DEVICE_DIR + BODY + '''
  await checks();
} catch (error) {
  log("fatal", String(error && error.stack || error).slice(0, 600));
}
log("done", "bun");
setTimeout(() => process.exit(0), 500);
'''

GRANT_JS = """
var key = org.autojs.autojs.core.pref.keys.CredentialKeys.BUN_HOST_CAPABILITY_GRANT.key(AJ6_GRANT);
var before = key.storedOrNull();
if (AJ6_VALUE === 'absent') key.set(null, true); else key.set(java.lang.Boolean.valueOf(AJ6_VALUE === 'true'), true);
var after = key.storedOrNull();
console.log('AJ6SPEECH grant=' + JSON.stringify([AJ6_RUN, before === null ? 'absent' : String(before), after === null ? 'absent' : String(after)]));
"""

CHECKS = ["recognize.timestamps", "listen.timestamps", "resident", "wake", "microphone.busy"]


def adb(serial, *args, check=False, timeout=120):
    return subprocess.run(["adb", "-s", serial, *args], capture_output=True, text=True, encoding="utf-8",
                          errors="replace", check=check, timeout=timeout)


def shell(serial, command):
    return adb(serial, "shell", command).stdout


def version(serial, package):
    found = re.search(r"versionCode=(\d+)", shell(serial, "dumpsys package " + package))
    name = re.search(r"versionName=(\S+)", shell(serial, "dumpsys package " + package))
    return "%s (%s)" % (name.group(1), found.group(1)) if found and name else None


def front(serial):
    """Force-stops the host and starts its launcher activity in a cleared task, so the script runs with the host in front."""
    shell(serial, "am force-stop " + HOST)
    out = shell(serial, "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " + HOST)
    activity = next((line.strip() for line in out.splitlines() if line.strip().startswith(HOST + "/") and "leakcanary" not in line), None)
    if activity:
        shell(serial, "am start -f 0x10008000 -n " + activity)
        time.sleep(4)


def run(serial, files, main, wait, on_line=None):
    """Pushes [files] (name to text, or a path for binary files) into a fresh device directory, runs [main] and returns
    the AJ6SPEECH lines as a dict; [on_line] sees every parsed line while the script runs."""
    local = pathlib.Path(__file__).resolve().parent / "__pycache__"
    local.mkdir(exist_ok=True)
    shell(serial, "rm -rf '%s'; mkdir -p '%s'" % (DEVICE_DIR, DEVICE_DIR))
    for name, content in files.items():
        if isinstance(content, pathlib.Path):
            adb(serial, "push", str(content), "%s/%s" % (DEVICE_DIR, name), check=True)
            continue
        path = local / name
        path.write_text(content, encoding="utf-8", newline="\n")
        try:
            adb(serial, "push", str(path), "%s/%s" % (DEVICE_DIR, name), check=True)
        finally:
            path.unlink(missing_ok=True)
    front(serial)
    adb(serial, "logcat", "-c")
    process = subprocess.Popen(["adb", "-s", serial, "logcat", "-v", "raw", "-s", "GlobalConsole:*"],
                               stdout=subprocess.PIPE, text=True, encoding="utf-8", errors="replace")
    results, finished, errors = {}, threading.Event(), []

    def read():
        for raw in process.stdout:
            line = PREFIX.sub("", raw.rstrip("\r\n"))
            match = LINE.match(line)
            if not match:
                if "Error" in line:
                    errors.append(line[:300])
                continue
            try:
                value = json.loads(match.group(2))
            except ValueError:
                value = match.group(2)
            results[match.group(1)] = value
            if on_line:
                on_line(match.group(1), value)
            if match.group(1) in ("done", "grant"):
                finished.set()

    threading.Thread(target=read, daemon=True).start()
    try:
        time.sleep(0.5)
        adb(serial, "shell", "am", "start", "-n", "%s/%s" % (HOST, RUN_ACTIVITY), "-e", "path", "%s/%s" % (DEVICE_DIR, main), check=True)
        finished.wait(wait)
    finally:
        process.kill()
        shell(serial, "rm -rf '%s'" % DEVICE_DIR)
    if errors and "done" not in results:
        results["consoleErrors"] = errors[:5]
    return results


def set_grant(serial, name, value):
    """Sets the host's Bun grant [name] to 'true' / 'false' / 'absent' and returns its previous value."""
    token = uuid.uuid4().hex[:8]
    script = "var AJ6_RUN = '%s', AJ6_GRANT = '%s', AJ6_VALUE = '%s';%s" % (token, name, value, GRANT_JS)
    found = run(serial, {"grant.js": script}, "grant.js", 30).get("grant")
    if not found or found[0] != token:
        sys.exit("FAIL grant %s: no answer from the host script" % name)
    print("INFO grant %s: %s -> %s" % (name, found[1], found[2]), flush=True)
    return found[1]


def rival(serial):
    """Starts the other app's recording (6 s) without waiting for it: the script is listening already."""
    subprocess.Popen(["adb", "-s", serial, "shell", "am", "start", "-n", "%s/%s" % (TEST, RIVAL), "--ei", "run", "1", "--el", "millis", "6000"],
                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def bun_main():
    """The Bun script: the directive, then the recording as base64, then the rest of BUN_MAIN."""
    head, rest = BUN_MAIN.split(chr(10), 1)
    return chr(10).join([head, "const AJ6_RECORDING = %s;" % json.dumps(base64.b64encode(RECORDING.read_bytes()).decode("ascii")), rest])


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("serial")
    parser.add_argument("--runtimes", default="node,bun")
    args = parser.parse_args()
    serial = args.serial
    for package in (PLUGIN, TEST):
        shell(serial, "pm grant %s android.permission.RECORD_AUDIO" % package)
    print("INFO host=%s plugin=%s node=%s bun=%s" % (version(serial, HOST), version(serial, PLUGIN), version(serial, NODE), version(serial, BUN)), flush=True)
    failures = 0
    for runtime in [r.strip() for r in args.runtimes.split(",") if r.strip()]:
        saved = None
        on_line = lambda key, value: rival(serial) if key == "rival" else None
        try:
            if runtime == "node":
                files = {"project.json": json.dumps({"type": "node", "main": "main.cjs", "node": {"timeoutMs": 180000, "permissions": ["speech"]}}),
                         "package.json": json.dumps({"name": "aj6-macaw-runtime-speech", "private": True}),
                         "main.cjs": NODE_MAIN, "zh.wav": RECORDING}
                results = run(serial, files, "main.cjs", 180, on_line)
            elif runtime == "bun":
                saved = set_grant(serial, "speech.control", "true")
                results = run(serial, {"main.bun.js": bun_main(), "zh.wav": RECORDING}, "main.bun.js", 180, on_line)
            else:
                sys.exit("unknown runtime " + runtime)
        finally:
            if saved is not None:
                set_grant(serial, "speech.control", saved)
        print("INFO %s capabilities=%s" % (runtime, json.dumps(results.get("capabilities"), ensure_ascii=False)), flush=True)
        for name in CHECKS:
            value = results.get(name)
            ok = isinstance(value, dict) and value.get("ok") is True
            failures += not ok
            print("%s %s %s %s" % ("PASS" if ok else "FAIL", runtime, name, json.dumps(value, ensure_ascii=False)[:700]), flush=True)
        for extra in ("fatal", "listen.error", "wake.error", "consoleErrors"):
            if extra in results:
                print("INFO %s %s %s" % (runtime, extra, json.dumps(results[extra], ensure_ascii=False)[:600]), flush=True)
        if "done" not in results:
            failures += 1
            print("FAIL %s: the script did not finish" % runtime, flush=True)
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()
