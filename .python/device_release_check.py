"""Release candidate checks that need the installed release build on one device (roadmap P9.5.4, P9.5.5, D119, D180).

    py .python/device_release_check.py snapshot <serial> <file> [--enroll] [--seed]
                                                                             what the installed build keeps across an update, to <file>
    py .python/device_release_check.py compare <serial> <file> [--remove]    the same after the update, against <file>
    py .python/device_release_check.py language <serial>                     speech.detectLanguage goes sentence by sentence
    py .python/device_release_check.py offer <serial> <archive> <modelId>    a version 1 model is offered its update
    py .python/device_release_check.py remove <serial> <modelId>...          removes models that a check installed
    py .python/device_release_check.py resident <serial>                     one resident wake word hit (AutoJs6 6.8.1+, speaker)
    py .python/device_release_check.py features <serial> [--tests timestamps,pause,yield,voice]
                                                                             the 1.7.0 features (AutoJs6 6.8.1 with P15, silent)

`snapshot` and `compare` cover the catalog version, the installed models with their sizes and the default models, and the
enrolled speakers, and since 1.6.0 (P11.5.2) the plugin's settings document as AutoJs6 exports it (1.5.0+, every
value must stay) and `speech.resident.get()` (6.8.1+, the 1.5.0 wake words must come back in order with the action
"open"); an update from a version without the settings provider (1.4.0 and earlier) only reports the document after
the update. A device without any speaker gets `release-check-reader` from the LibriSpeech reader with `--enroll`
(it needs a host with contract v2 and the speaker model), so that the voiceprint store has something to keep; `compare`
verifies the same recording again and `--remove` then removes that one speaker. Other speakers are never touched.

`language` needs the langid model and contract v2. `offer` imports the mirror archive of version 1 (speech-models-v1, the
file comes from the caller) with speech.models.importFile, which leaves it a catalog model of version 1, and reads
updateAvailable and latestVersionCode. The home screen and the update itself are for the person at the phone: their
dialogs are not answered here.

`features` (roadmap P15.7.2) runs the 1.7.0 features on the installed release build through AutoJs6 scripts, since the
instrumented tests of P15.3 / P15.4 need the debug build, and plays nothing: `timestamps` recognizes the baseline files
with `timestamps: true` (streaming and SenseVoice) and through an external `listen`, and checks that the words of every
segment join to its text and that their times never go back and stay inside it; `pause` pauses and resumes a wake
session from the script (the active recordings of the device must drop to none and come back) and the resident wake
word (`speech.resident.pause()` / `resume()` / `paused`); `yield` opens a background wake session with `autoYield: true`
and starts the rival recorder of the test APK (`am start`, it records 4 s; install the test APK and `pm grant` it
RECORD_AUDIO first) and expects `paused` and `resumed` with the reason "app", the latter within 5 s after the rival stops;
`voice` installs the recommended Chinese voice of release 4 when missing and synthesizes Chinese text without a model:
it must be `tts.matcha.icefall.zh-en` with speaker 0 unless a default voice was chosen (D235); a model installed for the
run is removed again.

Output: PASS / FAIL per item and the key numbers. A secure lock screen keeps activities from starting: unlock the device first.
"""
import argparse
import json
import os
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import device_host_scripts as hs  # noqa: E402

READER = "release-check-reader"
MIXED = "language-mixed"
MIXED_LANGUAGES = {"zh", "en", "ru"}
MAX_SCORE_DRIFT = 0.01

STATE = hs.COMMON + """
function state() {
    var c = speech.capabilities();
    r.version = c.versionName + " (" + c.versionCode + ")";
    r.catalog = c.catalogVersion;
    r.microphone = c.microphoneGranted;
    r.models = speech.models.list({ installed: true }).map(function (m) {
        return { id: m.id, version: m.version, bytes: m.installedBytes, source: m.source, isDefault: !!m.isDefault };
    });
    r.hasSpeaker = typeof speech.speaker !== "undefined";
    r.speakers = r.hasSpeaker ? speech.speaker.list().map(function (s) { return { name: s.name, samples: s.samples, modelId: s.modelId }; }) : [];
    // The settings document of the plugin's settings transfer provider (1.5.0+), read the way AutoJs6 exports it.
    try {
        var host = context.getPackageName();
        var extras = new android.os.Bundle();
        extras.putInt("protocolVersion", 1);
        extras.putString("hostPackageName", host);
        extras.putLong("hostVersionCode", context.getPackageManager().getPackageInfo(host, 0).getLongVersionCode());
        extras.putString("purpose", "export");
        var uri = android.net.Uri.parse("content://%(package)s.autojs6.settings");
        var answer = context.getContentResolver().call(uri, "exportSettings", null, extras);
        r.settings = answer && answer.getString("payload") !== null ? String(answer.getString("payload")) : null;
    } catch (e) { r.settings = null; r.settingsError = String(e); }
    r.resident = null;
    if (typeof speech.resident !== "undefined" && typeof speech.resident.get === "function") {
        try {
            var got = speech.resident.get();
            r.resident = { enabled: !!got.enabled, rules: got.rules.map(function (x) { return { keyword: String(x.keyword), action: String(x.action) }; }) };
        } catch (e) { r.resident = { error: String(e) }; }
    }
}
"""

hs.SCRIPTS["release-state"] = STATE + """
try {
    if ("%(seed)s") {
        // A 1.5.0 settings document with custom wake words, imported the way AutoJs6 imports it, so that the update has
        // stored words to carry over (a phone on the default words has none).
        var seedHost = context.getPackageName();
        var seedExtras = new android.os.Bundle();
        seedExtras.putInt("protocolVersion", 1);
        seedExtras.putString("hostPackageName", seedHost);
        seedExtras.putLong("hostVersionCode", context.getPackageManager().getPackageInfo(seedHost, 0).getLongVersionCode());
        seedExtras.putString("purpose", "import");
        seedExtras.putString("payload", JSON.stringify({
            format: "autojs6-plugin-settings", formatVersion: 1, packageName: "%(package)s", versionCode: 177, versionName: "1.5.0",
            settings: { "resident-wake": { keywords: { t: "string", v: "%(seed)s".split("|").join("\\n") } } }
        }));
        var seeded = context.getContentResolver().call(android.net.Uri.parse("content://%(package)s.autojs6.settings"), "importSettings", null, seedExtras);
        r.seeded = seeded ? seeded.getInt("written", -1) : -1;
    }
    state();
    if (%(enroll)s && r.hasSpeaker) {
        if (!r.speakers.length) {
            var files = [1, 2, 3].map(function (i) { return dir + "/libri-a-enroll-" + i + ".wav"; });
            speech.speaker.enroll("%(reader)s", files, { replace: true });
            state();
        }
    }
    if (r.speakers.some(function (s) { return s.name === "%(reader)s"; })) {
        var v = speech.speaker.verify("%(reader)s", dir + "/libri-a-trial-1.wav");
        r.readerScore = v.score; r.readerMatched = v.matched;
        if (%(remove)s) r.readerRemoved = speech.speaker.remove("%(reader)s");
    }
    done();
} catch (e) { fail(e); }
"""

hs.SCRIPTS["release-language"] = hs.COMMON + """
r.hasAnalysis = typeof speech.detectLanguage === "function";
if (!r.hasAnalysis) { done(); exit(); }
try {
    var t = Date.now();
    var x = speech.detectLanguage(dir + "/%(mixed)s.wav");
    r.ms = Date.now() - t; r.language = x.language; r.modelId = x.modelId; r.durationMillis = x.durationMillis;
    r.segments = x.segments.map(function (s) { return { start: s.startMillis, end: s.endMillis, language: s.language }; });
    r.candidates = x.candidates.map(function (c) { return { language: c.language, score: c.score }; });
    done();
} catch (e) { fail(e); }
"""

hs.SCRIPTS["release-offer"] = hs.COMMON + """
function row() {
    return speech.models.list({ kind: "tts" }).filter(function (m) { return m.id === "%(model)s"; })[0];
}
try {
    r.before = (row() || {}).version;
    var m = speech.models.importFile(dir + "/model.tar", { acceptLicense: true });
    r.imported = m.id; r.importedVersion = m.version;
    var now = row();
    r.version = now.version; r.update = now.updateAvailable; r.latest = now.latestVersionCode; r.source = now.source;
    done();
} catch (e) { fail(e); }
"""


hs.SCRIPTS["release-remove"] = hs.COMMON + """
try {
    r.removed = [%(models)s].map(function (id) { return [id, speech.models.remove(id)]; });
    done();
} catch (e) { fail(e); }
"""


def fresh(serial):
    hs.adb(serial, "shell", "rm", "-rf", hs.REMOTE, check=False)
    hs.adb(serial, "shell", "mkdir", "-p", hs.REMOTE)


def run_script(serial, name, values, seconds):
    if not hs.start(serial, name, values):
        print(f"{hs.label(serial)}: {name}: BLOCKED the script did not start (unlock the device; AutoJs6 needs all-files access)")
        return None
    r = hs.result(serial, name, seconds)
    hs.adb(serial, "shell", "rm", "-rf", hs.REMOTE, check=False)
    if r is None:
        print(f"{hs.label(serial)}: {name}: FAIL no result")
    elif r["errors"]:
        print(f"{hs.label(serial)}: {name}: FAIL {' '.join(r['errors'])}")
        return None
    return r


def state(serial, enroll, remove, seed=""):
    fresh(serial)
    for wav in sorted(hs.SPEAKER_AUDIO.glob("libri-a-enroll-*.wav")) + [hs.SPEAKER_AUDIO / "libri-a-trial-1.wav"]:
        hs.adb(serial, "push", str(wav), f"{hs.REMOTE}/{wav.name}")
    values = {"enroll": "true" if enroll else "false", "remove": "true" if remove else "false", "reader": READER, "package": hs.PLUGIN, "seed": seed}
    return run_script(serial, "release-state", values, 360)


def flatten(value, prefix=""):
    """Path -> leaf value of a parsed settings document."""
    if isinstance(value, dict):
        out = {}
        for key, item in value.items():
            out.update(flatten(item, f"{prefix}/{key}"))
        return out
    if isinstance(value, list):
        out = {}
        for index, item in enumerate(value):
            out.update(flatten(item, f"{prefix}[{index}]"))
        return out
    return {prefix: value}


def resident_words(settings):
    """The wake words of the 1.5.0 `keywords` entry of a settings document (one per line), or None."""
    for path, value in flatten(json.loads(settings)).items():
        if path == "/settings/resident-wake/keywords/v" and isinstance(value, str):
            return [line.strip() for line in value.splitlines() if line.strip()]
    return None


def run_snapshot(serial, path, enroll, seed=""):
    r = state(serial, enroll, False, seed)
    if r is None:
        return False
    kept = {key: r.get(key) for key in ("version", "catalog", "microphone", "models", "hasSpeaker", "speakers", "readerScore", "readerMatched",
                                        "settings", "resident")}
    if r.get("settings") is None:
        print(f"{hs.label(serial)}: snapshot: no settings document ({r.get('settingsError', 'the plugin has no settings transfer provider')})")
    Path(path).write_text(json.dumps(kept, ensure_ascii=False, indent=1), encoding="utf-8")
    defaults = [m["id"] for m in r["models"] if m["isDefault"]]
    if seed:
        print(f"{hs.label(serial)}: snapshot: seeded {len(seed.split('|'))} wake words, {r.get('seeded')} written")
    print(f"{hs.label(serial)}: snapshot: {r['version']}, catalog {r['catalog']}, {len(r['models'])} models, {len(defaults)} defaults, "
          f"{len(r['speakers'])} speakers{' (' + READER + ' score %.3f)' % r['readerScore'] if 'readerScore' in r else ''}")
    return True


def run_compare(serial, path, remove):
    base = json.loads(Path(path).read_text(encoding="utf-8"))
    r = state(serial, False, remove)
    if r is None:
        return False
    print(f"{hs.label(serial)}: compare: {base['version']} -> {r['version']}")
    rows = [
        # An update may bring a newer bundled catalog (1.7.0: release 4); it never goes back (D173).
        ("catalog", r["catalog"] >= base["catalog"], f"{base['catalog']} -> {r['catalog']}"),
        ("microphone", base["microphone"] == r["microphone"], str(r["microphone"])),
        ("models", base["models"] == r["models"], f"{len(base['models'])} -> {len(r['models'])}, {sum(m['bytes'] or 0 for m in r['models'])} bytes"),
        ("speakers", base["speakers"] == r["speakers"], f"{len(base['speakers'])} -> {len(r['speakers'])}"),
    ]
    if base.get("readerScore") is not None:  # the snapshot keeps the key as null when no speaker was there to verify
        score = r.get("readerScore") if r.get("readerScore") is not None else -9
        drift = abs(base["readerScore"] - score)
        rows.append(("voiceprint", drift <= MAX_SCORE_DRIFT and r.get("readerMatched") is True, f"score {base['readerScore']:.3f} -> {score:.3f}"))
    if remove and "readerRemoved" in r:
        rows.append((f"remove {READER}", r["readerRemoved"] is True, ""))
    if base.get("settings") and r.get("settings"):
        # Every value of the older document is still there after the update (the newer one may add entries, such as `rules`).
        before = flatten(json.loads(base["settings"])["settings"], "/settings")
        after = flatten(json.loads(r["settings"])["settings"], "/settings")
        changed = sorted(path for path, value in before.items() if after.get(path, object()) != value)
        rows.append(("settings", not changed, f"{len(before) - len(changed)} / {len(before)} values kept" + (f", changed {', '.join(changed)}" if changed else "")))
        words = resident_words(base["settings"])
        resident = r.get("resident")
        if words is not None and resident is not None:
            rules = resident.get("rules") or []
            kept_words = [rule["keyword"] for rule in rules]
            actions = sorted({rule["action"] for rule in rules})
            rows.append(("resident wake words", kept_words == words and actions in ([], ["open"]),
                         f"{len(words)} -> {len(kept_words)} words, actions {actions}, switch {'on' if resident.get('enabled') else 'off'}"))
    elif base.get("settings") is None and r.get("settings") is not None:
        # An update from a version without the settings transfer provider (1.4.0 and earlier): nothing to compare, the
        # document and the wake words after the update are only reported.
        # zh-CN: 从没有设置传输 provider 的版本 (1.4.0 及更早) 升级: 无可比对, 只报告升级后的文档与唤醒词.
        entries = len(flatten(json.loads(r["settings"])["settings"], "/settings"))
        resident = r.get("resident") or {}
        rules = resident.get("rules") or []
        rows.append(("settings", True, f"not compared ({base['version']} has no settings provider), {entries} values after the update, "
                                       f"resident wake words {[rule['action'] for rule in rules]}, switch {'on' if resident.get('enabled') else 'off'}"))
    elif base.get("settings") is not None or r.get("settings") is not None:
        rows.append(("settings", False, f"document missing ({r.get('settingsError', 'before')})"))
    for name, passed, detail in rows:
        print(f"    {name}: {'PASS' if passed else 'FAIL'} {detail}")
    return all(row[1] for row in rows)


def run_language(serial):
    fresh(serial)
    hs.adb(serial, "push", str(hs.ANALYSIS_AUDIO / f"{MIXED}.wav"), f"{hs.REMOTE}/{MIXED}.wav")
    r = run_script(serial, "release-language", {"mixed": MIXED}, 300)
    if r is None:
        return False
    if not r["hasAnalysis"]:
        print(f"{hs.label(serial)}: language: BLOCKED this AutoJs6 build has no speech.detectLanguage")
        return False
    heard = [s["language"] for s in r["segments"]]
    share = abs(sum(c["score"] for c in r["candidates"]) - 1) < 0.01
    ok = MIXED_LANGUAGES <= set(heard) and share and len(heard) >= len(MIXED_LANGUAGES)
    print(f"{hs.label(serial)}: language: {'PASS' if ok else 'FAIL'} {', '.join(heard)} in {r['ms']} ms ({r['durationMillis']} ms of audio), "
          f"overall {r['language']}, {r['modelId']}")
    return ok


def run_offer(serial, archive, model):
    fresh(serial)
    hs.adb(serial, "push", str(archive), f"{hs.REMOTE}/model.tar")
    r = run_script(serial, "release-offer", {"model": model}, 300)
    if r is None:
        return False
    ok = r["imported"] == model and r["version"] == 1 and r["update"] is True and r["latest"] == 2 and r["source"] == "catalog"
    print(f"{hs.label(serial)}: offer: {'PASS' if ok else 'FAIL'} {model} imported as v{r['version']} ({r['source']}), updateAvailable {r['update']}, latestVersionCode {r['latest']}")
    return ok


# 1.5.0 wake words for `snapshot --seed` (kept in the source: non-ASCII arguments do not survive Git Bash on Windows).
SEED_WORDS = "小鹦小鹦|Hey Macaw|开始打卡"
RESIDENT_KEYWORD = "朱丽楠"

hs.SCRIPTS["release-resident"] = hs.COMMON + """
if (typeof speech.resident === "undefined" || typeof speech.resident.get !== "function") { r.blocked = "no speech.resident"; done(); exit(); }
var original = null, wasOn = false, restored = false, finished = false, hit = null, started = 0;
function restore() {
    if (original === null || restored) return;
    restored = true;
    try { speech.resident.set({ rules: original }); } catch (e) { r.errors.push("restore rules " + e.code); }
    try { if (!wasOn) speech.resident.disable(); } catch (e) { r.errors.push("restore switch " + e.code); }
    try {
        var back = speech.resident.get();
        r.restoredRules = JSON.stringify(back.rules.map(function (x) { return String(x.keyword) + "/" + String(x.action); })) ===
            JSON.stringify(original.map(function (x) { return x.keyword + "/" + x.action; }));
        r.restoredOn = !!back.enabled;
    } catch (e) { r.errors.push("read back " + e.code); }
}
function finish() {
    if (finished) return;
    finished = true;
    try { media.stopMusic(); } catch (e) {}
    try { speech.resident.off("hit"); } catch (e) {}
    r.hit = hit;
    restore();
    done();
    exit();
}
try {
    var got = speech.resident.get();
    wasOn = !!got.enabled;
    original = got.rules.map(function (x) {
        var o = { keyword: String(x.keyword), action: String(x.action) };
        if (x.script) o.script = String(x.script);
        if (x.arguments) o.arguments = String(x.arguments);
        return o;
    });
    r.before = { on: wasOn, rules: original.length };
    var rules = original.filter(function (x) { return x.keyword !== "%(keyword)s"; }).slice(0, 9).concat([{ keyword: "%(keyword)s", action: "notify" }]);
    speech.resident.set({ rules: rules });
    speech.resident.on("hit", function (h) {
        if (hit === null && String(h.keyword) === "%(keyword)s") { hit = { afterMs: Date.now() - started, action: String(h.action) }; finish(); }
    });
    var sw = speech.resident.enable();
    r.enable = { started: !!sw.started, restartNeeded: !!sw.restartNeeded };
    setTimeout(function () { started = Date.now(); media.playMusic(dir + "/wake.wav", 1, false); }, 4000);
    setTimeout(finish, 22000);
} catch (e) { fail(e); restore(); done(); exit(); }
"""


def run_resident(serial):
    """One resident wake word hit on the installed build: a test word with the action "notify" is added for the run, the
    keyword recording plays through the speaker, `on('hit')` must receive it; the rules and the switch are put back."""
    os.environ.setdefault("MACAW_VOLUME_PERCENT", "70")
    fresh(serial)
    hs.adb(serial, "push", str(hs.AUDIO / "kws-zh-6.wav"), f"{hs.REMOTE}/wake.wav")
    with hs.Volume(serial):
        r = run_script(serial, "release-resident", {"keyword": RESIDENT_KEYWORD}, 60)
    if r is None:
        return False
    if r.get("blocked"):
        print(f"{hs.label(serial)}: resident: BLOCKED {r['blocked']}")
        return False
    hit = r.get("hit")
    restored = r.get("restoredRules") is True and r.get("restoredOn") == r["before"]["on"]
    ok = bool(hit) and restored
    print(f"{hs.label(serial)}: resident: {'PASS' if ok else 'FAIL'} "
          f"{'hit after %d ms (action %s)' % (hit['afterMs'], hit['action']) if hit else 'no hit'}, enable {r.get('enable')}, "
          f"{r['before']['rules']} rules and switch {'on' if r['before']['on'] else 'off'} {'restored' if restored else 'NOT restored'}")
    return ok


MATCHA = "tts.matcha.icefall.zh-en"
VOICE_TEXT = "今天的天气很好, 我们去公园散步吧."
RIVAL = "io.github.supermonster003.autojs6.plugin.three.macaw.speech.test/io.github.supermonster003.autojs6.plugin.three.macaw.speech.RivalRecorderActivity"
RIVAL_MILLIS = 4000
FEATURES = ("timestamps", "pause", "yield", "voice")

RECORDINGS = """
var audioManager = context.getSystemService(android.content.Context.AUDIO_SERVICE);
function recordings() { return audioManager.getActiveRecordingConfigurations().size(); }
"""

hs.SCRIPTS["release-timestamps"] = hs.COMMON + """
function compact(text) { return String(text).replace(/\\s+/g, ""); }
function check(label, segments, bounded) {
    var o = { label: label, segments: segments.length, words: 0, problems: [] };
    segments.forEach(function (s, i) {
        var w = s.words;
        if (!w || w.length === 0) { if (compact(s.text).length > 0) o.problems.push(i + ": no words"); return; }
        o.words += w.length;
        if (compact(w.map(function (x) { return x.text; }).join("")) !== compact(s.text)) o.problems.push(i + ": words do not join to the text");
        var last = -1;
        for (var k = 0; k < w.length; k++) {
            var a = w[k].startMillis, b = w[k].endMillis;
            if (a < last) o.problems.push(i + "." + k + ": start goes back");
            if (b < a) o.problems.push(i + "." + k + ": end before start");
            if (bounded && (a < s.startMillis || b > s.endMillis)) o.problems.push(i + "." + k + ": outside the segment");
            last = a;
        }
        if (bounded && w[w.length - 1].endMillis !== s.endMillis) o.problems.push(i + ": last end " + w[w.length - 1].endMillis + " is not the segment end " + s.endMillis);
    });
    o.problems = o.problems.slice(0, 5);
    return o;
}
function file(label, name, model) {
    var t = Date.now();
    var x = speech.recognize(dir + "/" + name + ".wav", { model: model, timestamps: true });
    var o = check(label, x.segments, true);
    o.ms = Date.now() - t;
    o.warnings = (x.warnings || []).map(function (w) { return String(w.code || w); });
    return o;
}
r.checks = [];
try {
    r.checks.push(file("streaming en", "en", "%(streaming)s"));
    r.checks.push(file("SenseVoice zh", "zh", "%(sense)s"));
    r.checks.push(file("SenseVoice zh-en", "mixed-zh-en", "%(sense)s"));
} catch (e) { fail(e); exit(); }
var finals = [];
var bytes = files.readBytes(dir + "/en.wav");
var pcm = java.util.Arrays.copyOfRange(bytes, 44, bytes.length);
var s = speech.listen({ source: "external", model: "%(streaming)s", timeoutMillis: 0, timestamps: true });
s.on("ready", function () {
    for (var i = 0; i < pcm.length; i += 64000) s.feed(java.util.Arrays.copyOfRange(pcm, i, Math.min(pcm.length, i + 64000)));
    s.stop();
});
s.on("final", function (e) { finals.push({ text: e.text, words: e.words }); });
s.on("warning", function (e) { r.warnings.push(e.code); });
s.on("error", function (e) { r.errors.push(e.code + " " + e.message); });
s.on("end", function (e) {
    var o = check("external listen en", finals, false);
    o.end = e.reason;
    r.checks.push(o);
    done();
    exit();
});
setTimeout(function () { r.errors.push("external listen did not end"); done(); exit(); }, 60000);
"""

hs.SCRIPTS["release-pause"] = hs.COMMON + RECORDINGS + """
r.counts = {};
try {
    var g = speech.resident.get();
    r.resident = { enabled: !!g.enabled, autoYield: g.autoYield, pausedBefore: g.paused };
    r.resident.pauseAnswer = speech.resident.pause().paused;
    r.resident.pausedProperty = speech.resident.paused;
    r.resident.pausedInGet = speech.resident.get().paused;
    r.resident.resumeAnswer = speech.resident.resume().paused;
    r.resident.pausedAfter = speech.resident.paused;
} catch (e) { r.errors.push("resident " + String(e.code || "") + " " + String(e.message || e)); }
var t0 = 0;
var w = speech.wake(["%(keyword)s"], { background: true, autoYield: false });
w.on("ready", function () {
    t0 = Date.now();
    r.counts.ready = recordings();
    setTimeout(function () { r.counts.beforePause = recordings(); w.pause(); }, 2000);
    setTimeout(function () { r.counts.paused = recordings(); r.statePaused = String(w.state); }, 3500);
    setTimeout(function () { w.resume(); }, 5000);
    setTimeout(function () { r.counts.resumed = recordings(); r.stateResumed = String(w.state); w.stop(); }, 7500);
});
w.on("paused", function (e) { r.events.push("paused:" + e.reason + "@" + (Date.now() - t0)); });
w.on("resumed", function (e) { r.events.push("resumed:" + e.reason + "@" + (Date.now() - t0)); });
w.on("warning", function (e) { r.warnings.push(e.code); });
w.on("error", function (e) { r.errors.push(e.code + " " + e.message); });
w.on("end", function (e) { r.events.push("end:" + e.reason); done(); exit(); });
setTimeout(function () { r.errors.push("timeout"); try { w.stop(); } catch (x) {} done(); exit(); }, 30000);
"""

hs.SCRIPTS["release-yield"] = hs.COMMON + RECORDINGS + """
var trace = [], last = -1, poll = null, finished = false;
function finish(reason) {
    if (finished) return;
    finished = true;
    if (poll) clearInterval(poll);
    r.trace = trace;
    r.end = reason;
    done();
    exit();
}
var w = speech.wake(["%(keyword)s"], { background: true, autoYield: true });
w.on("ready", function () {
    r.readyAt = Date.now();
    poll = setInterval(function () { var c = recordings(); if (c !== last) { trace.push([Date.now(), c]); last = c; } }, 100);
    files.write(dir + "/yield.ready", String(r.readyAt));
});
w.on("paused", function (e) { r.events.push(["paused", String(e.reason), Date.now()]); });
w.on("resumed", function (e) {
    r.events.push(["resumed", String(e.reason), Date.now()]);
    setTimeout(function () { w.stop(); }, 1500);
});
w.on("warning", function (e) { r.warnings.push(e.code); });
w.on("error", function (e) { r.errors.push(e.code + " " + e.message); });
w.on("end", function (e) { finish(e.reason); });
setTimeout(function () { r.errors.push("timeout"); try { w.stop(); } catch (x) {} finish("timeout"); }, 45000);
"""

hs.SCRIPTS["release-voice"] = hs.COMMON + """
try {
    r.defaultBefore = (speech.models.getDefault("tts") || {}).id || null;
    var row = speech.models.list({ kind: "tts" }).filter(function (m) { return m.id === "%(matcha)s"; })[0];
    r.listed = !!row;
    r.hadMatcha = !!(row && row.installed);
    if (!r.hadMatcha) {
        var t = Date.now();
        speech.models.install("%(matcha)s", { acceptLicense: true });
        r.installMs = Date.now() - t;
    }
    r.defaultAfter = (speech.models.getDefault("tts") || {}).id || null;
    var t2 = Date.now();
    var x = speech.synthesize("%(text)s", dir + "/voice.wav");
    r.ms = Date.now() - t2;
    r.modelId = x.modelId; r.speakerId = x.speakerId; r.durationMillis = x.durationMillis; r.sampleRate = x.sampleRate; r.sizeBytes = x.sizeBytes;
    r.warnings = (x.warnings || []).map(function (w) { return String(w.code || w); });
} catch (e) { r.errors.push(String(e.code || "") + " " + String(e.message || e)); }
try {
    if (r.installMs !== undefined) r.removed = speech.models.remove("%(matcha)s");
} catch (e) { r.errors.push("remove " + String(e.code || "") + " " + String(e.message || e)); }
done();
"""


def run_timestamps(serial):
    fresh(serial)
    for name in ("en", "zh", "mixed-zh-en"):
        hs.adb(serial, "push", str(hs.AUDIO / f"{name}.wav"), f"{hs.REMOTE}/{name}.wav")
    r = run_script(serial, "release-timestamps", {}, 180)
    if r is None:
        return False
    ok = len(r["checks"]) == 4
    for c in r["checks"]:
        good = c["words"] > 0 and not c["problems"]
        ok = ok and good
        extra = f", {c['ms']} ms" if "ms" in c else f", end {c.get('end')}"
        print(f"{hs.label(serial)}: timestamps {c['label']}: {'PASS' if good else 'FAIL'} {c['segments']} segments, {c['words']} words{extra}, "
              f"warnings {c.get('warnings') or '-'}{', ' + '; '.join(c['problems']) if c['problems'] else ''}")
    if r["warnings"]:
        print(f"    external listen warnings {r['warnings']}")
    return ok


def run_pause(serial):
    fresh(serial)
    r = run_script(serial, "release-pause", {"keyword": RESIDENT_KEYWORD}, 60)
    if r is None:
        return False
    res = r.get("resident") or {}
    resident_ok = res.get("pauseAnswer") is True and res.get("pausedProperty") is True and res.get("pausedInGet") is True \
        and res.get("resumeAnswer") is False and res.get("pausedAfter") is False
    print(f"{hs.label(serial)}: pause resident: {'PASS' if resident_ok else 'FAIL'} pause() -> paused {res.get('pauseAnswer')}, "
          f"paused {res.get('pausedProperty')} (get() {res.get('pausedInGet')}), resume() -> paused {res.get('resumeAnswer')}, "
          f"paused after {res.get('pausedAfter')}; switch {'on' if res.get('enabled') else 'off'}, autoYield {res.get('autoYield')}")
    counts = r["counts"]
    kinds = [e.split("@")[0] for e in r["events"]]
    session_ok = kinds[:2] == ["paused:script", "resumed:script"] and counts.get("beforePause", 0) >= 1 \
        and counts.get("paused") == 0 and counts.get("resumed", 0) >= 1 and r.get("statePaused") == "active"
    print(f"{hs.label(serial)}: pause session: {'PASS' if session_ok else 'FAIL'} events {', '.join(r['events'])}; active recordings "
          f"{counts.get('beforePause')} -> paused {counts.get('paused')} -> resumed {counts.get('resumed')}; state while paused "
          f"{r.get('statePaused')}, warnings {r['warnings'] or '-'}")
    return resident_ok and session_ok


def run_yield(serial):
    """autoYield: the rival recorder of the test APK records RIVAL_MILLIS while a background wake session listens. The
    active recordings of the device go 1 (the session) -> 2 (the rival starts) -> 1 (the session yields) -> 0 (the rival
    stops) -> 1 (the session resumes); the rival's stop is the change to 0."""
    fresh(serial)
    if not hs.start(serial, "release-yield", {"keyword": RESIDENT_KEYWORD}):
        print(f"{hs.label(serial)}: yield: BLOCKED the script did not start (unlock the device; AutoJs6 needs all-files access)")
        return False
    deadline = time.time() + 30
    while time.time() < deadline and not hs.adb(serial, "shell", "ls", f"{hs.REMOTE}/yield.ready", check=False).endswith("yield.ready"):
        time.sleep(0.5)
    time.sleep(1)
    started = hs.device_now(serial)
    hs.adb(serial, "shell", "am", "start", "-n", RIVAL, "--el", "millis", str(RIVAL_MILLIS))
    r = hs.result(serial, "release-yield", 60)
    hs.adb(serial, "shell", "rm", "-rf", hs.REMOTE, check=False)
    if r is None:
        print(f"{hs.label(serial)}: yield: FAIL no result")
        return False
    events = {kind: (reason, at) for kind, reason, at in reversed(r["events"])}
    paused, resumed = events.get("paused"), events.get("resumed")
    trace = r.get("trace") or []
    stops = [at for at, count in trace if count == 0 and paused and at >= paused[1]]
    stopped = stops[0] if stops else None
    pause_ms = paused[1] - started if paused else None
    resume_ms = resumed[1] - stopped if resumed and stopped else None
    ok = not r["errors"] and paused is not None and paused[0] == "app" and resumed is not None and resumed[0] == "app" \
        and pause_ms is not None and pause_ms <= 3000 and resume_ms is not None and 0 < resume_ms <= 5000
    shape = " -> ".join(str(count) for _, count in trace)
    print(f"{hs.label(serial)}: yield: {'PASS' if ok else 'FAIL'} paused {paused[0] if paused else '-'} {pause_ms} ms after the rival's start, "
          f"resumed {resumed[0] if resumed else '-'} {resume_ms} ms after it stopped ({RIVAL_MILLIS} ms recording); active recordings "
          f"{shape or '-'}; end {r.get('end')}, warnings {r['warnings'] or '-'}, errors {r['errors'] or '-'}")
    return ok


def run_voice(serial):
    fresh(serial)
    r = run_script(serial, "release-voice", {"matcha": MATCHA, "text": VOICE_TEXT}, 900)
    if r is None:
        return False
    chosen = r.get("defaultAfter") not in (None, MATCHA)
    if chosen:
        ok = r.get("modelId") == r["defaultAfter"]
        verdict = f"the chosen default {r['defaultAfter']} is kept (D235)"
    else:
        ok = r.get("modelId") == MATCHA and r.get("speakerId") == 0
        verdict = f"default {r.get('defaultAfter')}"
    ok = ok and r.get("durationMillis", 0) > 0 and not r["errors"]
    installed = "already installed" if r.get("hadMatcha") else f"installed in {r.get('installMs')} ms, removed {r.get('removed')}"
    print(f"{hs.label(serial)}: voice: {'PASS' if ok else 'FAIL'} {r.get('modelId')} speaker {r.get('speakerId')}, {r.get('durationMillis')} ms "
          f"at {r.get('sampleRate')} Hz in {r.get('ms')} ms; {verdict} (before {r.get('defaultBefore')}); Matcha {installed}; "
          f"warnings {r['warnings'] or '-'}")
    return ok


def run_features(serial, tests):
    runs = {"timestamps": run_timestamps, "pause": run_pause, "yield": run_yield, "voice": run_voice}
    results = {name: runs[name](serial) for name in tests}
    print(f"{hs.label(serial)}: features: {sum(results.values())} / {len(results)} PASS")
    return all(results.values())


def run_remove(serial, models):
    fresh(serial)
    r = run_script(serial, "release-remove", {"models": ",".join(json.dumps(m) for m in models)}, 60)
    if r is None:
        return False
    print(f"{hs.label(serial)}: remove: {r['removed']}")
    return True


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    snapshot = commands.add_parser("snapshot")
    snapshot.add_argument("serial")
    snapshot.add_argument("file")
    snapshot.add_argument("--enroll", action="store_true")
    snapshot.add_argument("--seed", action="store_true", help=f"store the wake words {SEED_WORDS!r} first through the settings import")
    compare = commands.add_parser("compare")
    compare.add_argument("serial")
    compare.add_argument("file")
    compare.add_argument("--remove", action="store_true")
    language = commands.add_parser("language")
    language.add_argument("serial")
    offer = commands.add_parser("offer")
    offer.add_argument("serial")
    offer.add_argument("archive")
    offer.add_argument("model")
    resident = commands.add_parser("resident")
    resident.add_argument("serial")
    remove = commands.add_parser("remove")
    remove.add_argument("serial")
    remove.add_argument("models", nargs="+")
    features = commands.add_parser("features")
    features.add_argument("serial")
    features.add_argument("--tests", default=",".join(FEATURES), help="a comma separated subset of " + ",".join(FEATURES))
    args = parser.parse_args(argv)
    if args.command == "snapshot":
        return 0 if run_snapshot(args.serial, args.file, args.enroll, SEED_WORDS if args.seed else "") else 1
    if args.command == "compare":
        return 0 if run_compare(args.serial, args.file, args.remove) else 1
    if args.command == "language":
        return 0 if run_language(args.serial) else 1
    if args.command == "resident":
        return 0 if run_resident(args.serial) else 1
    if args.command == "remove":
        return 0 if run_remove(args.serial, args.models) else 1
    if args.command == "features":
        tests = [name for name in args.tests.split(",") if name]
        unknown = set(tests) - set(FEATURES)
        if unknown:
            parser.error(f"unknown tests {sorted(unknown)}")
        return 0 if run_features(args.serial, tests) else 1
    return 0 if run_offer(args.serial, args.archive, args.model) else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
