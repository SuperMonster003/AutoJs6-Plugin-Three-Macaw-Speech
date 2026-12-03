"""speech.speak with an audio usage on one device (roadmap P15.2.1, D246).

    py .python/device_speak_usage.py <serial> [--all]

AutoJs6 6.8.0 and later hand every option of `speech.speak(text, options)` except `model` / `speaker` / `speed` to the
host `tts`, whose `usage` (alias `audioUsage`) chooses the AudioAttributes usage of the playback; the system TTS engine
of this plugin plays through the framework's AudioTrack in the plugin process with those attributes. The run speaks one
short phrase per case through AutoJs6's RunIntentActivity and, while it plays, reads the plugin's player from
`dumpsys audio` (usage, session) and its track from `dumpsys media.audio_flinger` (stream type, usage, and the gain in
dB, which includes the stream volume):

    alarm, notification, media, default (no usage), alias (audioUsage: "alarm")
        the result's `usage`, the player's usage and the track's stream type match the option
    alarm-media-muted
        media volume 0, alarm volume not 0: the alarm track has a finite gain while the music stream of its output
        thread is -inf, so the alarm volume alone decides the loudness
    media-media-muted (control)
        media volume 0: a media track has the gain -inf, which shows that the previous case tells the streams apart
    --all adds accessibility, assistant, navigation and voiceCommunication (the player's usage only: their stream
        types differ between Android versions)

The volume indexes and mute flags of ring, music, alarm and notification are recorded first, music, alarm and
notification are set to their lowest audible index for the run (the phrases are quiet) and everything is restored at
the end, also after a failure or Ctrl+C. The default TTS engine of the device is not changed: speech.speak always uses
this plugin as its engine. Output: one PASS / FAIL line per case with the numbers, no audio content.
A secure lock screen keeps activities from starting: unlock the device first. Nothing here answers a system dialog.
"""
import json
import re
import sys
import tempfile
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import device_host_scripts as hs  # noqa: E402

REMOTE = "/sdcard/Download/autojs6-macaw-usage"
PLUGIN = hs.PLUGIN
RING, MUSIC, ALARM, NOTIFICATION = 2, 3, 4, 5
STREAM_NAMES = {0: "VOICE_CALL", 1: "SYSTEM", 2: "RING", 3: "MUSIC", 4: "ALARM", 5: "NOTIFICATION", 10: "ACCESSIBILITY", 11: "ASSISTANT"}
# AudioAttributes.USAGE_* of the host's TtsAudioUsage mapping (AndroidTtsBackend.toPlatformUsage).
USAGES = {
    "media": ("USAGE_MEDIA", 1), "voiceCommunication": ("USAGE_VOICE_COMMUNICATION", 2), "alarm": ("USAGE_ALARM", 4),
    "notification": ("USAGE_NOTIFICATION", 5), "accessibility": ("USAGE_ASSISTANCE_ACCESSIBILITY", 11),
    "navigation": ("USAGE_ASSISTANCE_NAVIGATION_GUIDANCE", 12), "assistant": ("USAGE_ASSISTANT", 16),
}
STREAMS = {"media": MUSIC, "alarm": ALARM, "notification": NOTIFICATION}

# "This is a test text for checking the audio stream, it lasts a few seconds, please ignore it." (escapes: the script is
# ASCII, AutoJs6 reads them). About 8 s with the default Chinese voice.
TEXT = ("\\u8fd9\\u662f\\u4e00\\u6bb5\\u7528\\u6765\\u6838\\u5bf9\\u97f3\\u9891\\u6d41\\u7684\\u6d4b\\u8bd5\\u6587\\u5b57, "
        "\\u4f1a\\u6301\\u7eed\\u51e0\\u79d2\\u949f, \\u8bf7\\u5ffd\\u7565.")

SCRIPT = """
var out = "%(out)s";
files.write(out + ".started", String(Date.now()));
var t = Date.now();
Promise.resolve().then(function () { return speech.speak("%(text)s"%(options)s); }).then(function (v) {
    files.write(out, JSON.stringify({ ok: true, ms: Date.now() - t, status: String(v.status), usage: String(v.usage),
        engine: String(v.engine), voice: String(v.voice), duration: Number(v.duration) }));
}, function (e) {
    files.write(out, JSON.stringify({ ok: false, ms: Date.now() - t, error: String(e.code || "") + " " + String(e.message || e) }));
});
"""


def parse_players(dump, uid):
    """Players of `uid` in `dumpsys audio` as dicts {piid, pid, state, usage, session}."""
    players = []
    for line in dump.splitlines():
        if "AudioPlaybackConfiguration" not in line or f"u/pid:{uid}/" not in line:
            continue
        found = {key: re.search(pattern, line) for key, pattern in (
            ("piid", r"piid:(\d+)"), ("pid", rf"u/pid:{uid}/(\d+)"), ("state", r"state:(\w+)"),
            ("usage", r"usage=(USAGE_\w+)"), ("session", r"session(?:Id)?:(\d+)"))}
        players.append({key: (match.group(1) if match else None) for key, match in found.items()})
    return players


def parse_track(dump, pid, session):
    """The audio_flinger track of the client `pid` with `session`: {stream, usage, gainDb, streamDb} where streamDb
    maps the stream types to the dB of the track's output thread, or {"columns": header} when the dump has no
    `ST Usg CT G db` columns (Android 12 and later have them), or None when no such track is listed."""
    for block in dump.split("Output thread ")[1:]:
        lines = block.splitlines()
        header = ""
        for line in lines:
            if re.match(r"\s+Type\s+Id\s+Active\s+Client\s+Session", line) or re.match(r"\s+Name\s+Active\s+Client", line):
                header = line
                continue
            tokens = line.split()
            for index in range(len(tokens) - 1):
                if tokens[index] == str(pid) and tokens[index + 1] == str(session):
                    if not re.search(r"SRate\s+ST\s+Usg\s+CT\s+G db", header):
                        return {"columns": header.strip()}
                    volumes = re.search(r"Stream volumes in dB: (.*)", block)
                    stream_db = {}
                    if volumes:
                        for pair in volumes.group(1).split(","):
                            key, _, value = pair.strip().partition(":")
                            stream_db[int(key)] = float(value)
                    # ST is decimal, Usg hex (Tracks.cpp "%2u %3x"): USAGE_ASSISTANCE_ACCESSIBILITY 11 is "b".
                    return {"stream": int(tokens[index + 8]), "usage": int(tokens[index + 9], 16),
                            "gainDb": float(tokens[index + 11]), "streamDb": stream_db}
    return None


def stream_state(serial, stream):
    """(index, minimum, maximum, muted) of a stream; the index and range from `cmd media_session volume`, the mute flag
    from `dumpsys audio`."""
    out = hs.adb(serial, "shell", "cmd", "media_session", "volume", "--stream", str(stream), "--get", check=False)
    match = re.search(r"volume is (\d+) in range \[(\d+)\.\.(\d+)\]", out)
    if not match:
        return None
    dump = hs.adb(serial, "shell", "dumpsys", "audio", check=False)
    section = dump.split(f"- STREAM_{STREAM_NAMES[stream]}:", 1)
    muted = len(section) == 2 and re.search(r"^\s*Muted: true", section[1].split("- STREAM_", 1)[0], re.M) is not None
    return int(match.group(1)), int(match.group(2)), int(match.group(3)), muted


def set_stream(serial, stream, index):
    """`cmd media_session volume --set`, then `cmd audio set-volume` (API 30+) for systems that ignore the former."""
    hs.adb(serial, "shell", "cmd", "media_session", "volume", "--stream", str(stream), "--set", str(index), check=False)
    hs.adb(serial, "shell", "cmd", "audio", "set-volume", str(stream), str(index), check=False)


def set_muted(serial, stream, muted):
    hs.adb(serial, "shell", "cmd", "audio", "adj-mute" if muted else "adj-unmute", str(stream), check=False)


class Volumes:
    """Records ring, music, alarm and notification, restores them on exit (indexes first, then the mute flags)."""

    def __init__(self, serial):
        self.serial = serial
        self.saved = {stream: stream_state(serial, stream) for stream in (RING, MUSIC, ALARM, NOTIFICATION)}

    def describe(self, states=None):
        states = states or self.saved
        return ", ".join(f"{STREAM_NAMES[s].lower()} {v[0]}/{v[2]}{' muted' if v[3] else ''}" if v else f"{STREAM_NAMES[s].lower()} ?"
                         for s, v in states.items())

    def current(self):
        return {stream: stream_state(self.serial, stream) for stream in self.saved}

    def low(self, stream):
        """The lowest audible index of a stream, unmuted."""
        state = self.saved[stream]
        if state is None:
            return
        set_stream(self.serial, stream, max(1, state[1]))
        set_muted(self.serial, stream, False)

    def __enter__(self):
        return self

    def __exit__(self, *exc):
        for stream, state in self.saved.items():
            if state:
                set_stream(self.serial, stream, state[0])
        for stream, state in self.saved.items():
            if state and stream_state(self.serial, stream)[3] != state[3]:
                set_muted(self.serial, stream, state[3])


def plugin_uid(serial):
    listed = hs.adb(serial, "shell", "pm", "list", "packages", "-U", PLUGIN, check=False)
    for line in listed.splitlines():
        if line.strip().startswith(f"package:{PLUGIN} "):
            return line.split("uid:")[-1].strip()
    return None


def package_version(serial, package):
    dump = hs.adb(serial, "shell", "dumpsys", "package", package, check=False)
    name = re.search(r"versionName=(\S+)", dump)
    code = re.search(r"versionCode=(\d+)", dump)
    return f"{name.group(1)} ({code.group(1)})" if name and code else "not installed"


def run_case(serial, uid, name, options):
    """Starts one speech.speak and samples the player and track while it plays."""
    script = SCRIPT % {"out": f"{REMOTE}/{name}.json", "text": TEXT, "options": options}
    local = Path(tempfile.gettempdir()) / f"macaw-usage-{name}-{serial.replace(':', '_')}.js"
    local.write_text(script, encoding="utf-8")
    hs.adb(serial, "push", str(local), f"{REMOTE}/{name}.js")
    local.unlink()
    hs.adb(serial, "shell", "input", "keyevent", "KEYCODE_WAKEUP")
    hs.adb(serial, "shell", "am", "start", "-n", hs.launcher(serial))
    time.sleep(1.5)
    hs.adb(serial, "shell", "am", "start", "-a", "android.intent.action.VIEW", "-t", "application/x-javascript",
           "-d", f"file://{REMOTE}/{name}.js", "-n", f"{hs.HOST}/org.autojs.autojs.external.open.RunIntentActivity")
    sample = {"player": None, "track": None, "started": False}
    deadline = time.time() + 40
    while time.time() < deadline:
        if not sample["started"]:
            sample["started"] = hs.adb(serial, "shell", "ls", f"{REMOTE}/{name}.json.started", check=False).endswith(".started")
        players = [p for p in parse_players(hs.adb(serial, "shell", "dumpsys", "audio", check=False), uid) if p["state"] == "started"]
        if players:
            sample["player"] = players[0]
            sample["players"] = len(players)
            sample["track"] = parse_track(hs.adb(serial, "shell", "dumpsys", "media.audio_flinger", check=False),
                                          players[0]["pid"], players[0]["session"])
            if sample["track"] is not None:
                break
        if hs.adb(serial, "shell", "ls", f"{REMOTE}/{name}.json", check=False).endswith(".json"):
            break
        time.sleep(0.3)
    result = None
    deadline = time.time() + 60
    while time.time() < deadline:
        raw = hs.adb(serial, "shell", "cat", f"{REMOTE}/{name}.json", check=False)
        if raw.startswith("{"):
            result = json.loads(raw)
            break
        time.sleep(1)
    sample["result"] = result
    return sample


def judge(sample, usage, stream=None, audible=None):
    """(ok, details): the result, the player's usage, and the track's stream type, usage and gain when asked."""
    details, ok = [], True
    result, player, track = sample["result"], sample["player"], sample["track"]
    if not sample["started"] and result is None:
        return False, ["BLOCKED the script did not start (unlock the device; AutoJs6 needs all-files access)"]
    if not result or not result.get("ok"):
        return False, [f"result {result}"]
    platform, number = USAGES[usage]
    details.append(f"result status={result['status']} usage={result['usage']} {result['duration']} ms voice={result['voice']}")
    ok &= result["status"] == "done" and result["usage"] == usage and result["engine"] == PLUGIN
    if player is None:
        return False, details + ["no started player of the plugin seen"]
    details.append(f"player usage={player['usage']} session={player['session']} ({sample.get('players')} started)")
    ok &= player["usage"] == platform
    if track is None:
        return False, details + ["no audio_flinger track for the player"]
    if "columns" in track:
        details.append(f"audio_flinger has no stream / gain columns ({track['columns'][:80]})")
        return ok and stream is None and audible is None, details
    db = track["streamDb"]
    details.append(f"track stream={STREAM_NAMES.get(track['stream'], track['stream'])} usage={track['usage']} gain={track['gainDb']} dB "
                   f"(thread music={db.get(MUSIC)} alarm={db.get(ALARM)} notification={db.get(NOTIFICATION)} dB)")
    ok &= track["usage"] == number
    if stream is not None:
        ok &= track["stream"] == stream
    if audible is True:
        ok &= track["gainDb"] != float("-inf") and db.get(MUSIC) == float("-inf") and db.get(ALARM, float("-inf")) != float("-inf")
    if audible is False:
        ok &= track["gainDb"] == float("-inf")
    return ok, details


def run(serial, every):
    uid = plugin_uid(serial)
    print(f"{hs.label(serial)}: AutoJs6 {package_version(serial, hs.HOST)}, 3-Macaw Speech {package_version(serial, PLUGIN)}, "
          f"Android {hs.adb(serial, 'shell', 'getprop', 'ro.build.version.release')}, default TTS engine "
          f"{hs.adb(serial, 'shell', 'settings', 'get', 'secure', 'tts_default_synth', check=False)}, zen_mode "
          f"{hs.adb(serial, 'shell', 'settings', 'get', 'global', 'zen_mode', check=False)}")
    if uid is None:
        print(f"{hs.label(serial)}: BLOCKED 3-Macaw Speech is not installed")
        return False
    cases = [("alarm", ', { usage: "alarm" }', "alarm", ALARM), ("notification", ', { usage: "notification" }', "notification", NOTIFICATION),
             ("media", ', { usage: "media" }', "media", MUSIC), ("default", "", "media", MUSIC),
             ("alias", ', { audioUsage: "alarm" }', "alarm", ALARM)]
    if every:
        cases += [(u, f', {{ usage: "{u}" }}', u, None) for u in ("accessibility", "assistant", "navigation", "voiceCommunication")]
    passed = failed = 0
    hs.adb(serial, "shell", "rm", "-rf", REMOTE, check=False)
    hs.adb(serial, "shell", "mkdir", "-p", REMOTE)
    with Volumes(serial) as volumes:
        print(f"{hs.label(serial)}: volumes before the run: {volumes.describe()}")
        if None in volumes.saved.values():
            print(f"{hs.label(serial)}: BLOCKED no volume command (cmd media_session volume)")
            return False
        try:
            for stream in (MUSIC, ALARM, NOTIFICATION):
                volumes.low(stream)
            print(f"{hs.label(serial)}: volumes for the routing cases: {volumes.describe(volumes.current())}")
            for name, options, usage, stream in cases:
                ok, details = judge(run_case(serial, uid, name, options), usage, stream)
                passed, failed = passed + ok, failed + (not ok)
                print(f"{hs.label(serial)}: {name}: {'PASS' if ok else 'FAIL'}")
                for line in details:
                    print(f"    {line}")
            set_stream(serial, MUSIC, 0)
            now = volumes.current()
            print(f"{hs.label(serial)}: volumes for the muted media cases: {volumes.describe(now)}")
            ready = now[MUSIC][0] == 0 and now[ALARM][0] > 0
            for name, options, usage, stream, audible in (("alarm-media-muted", ', { usage: "alarm" }', "alarm", ALARM, True),
                                                          ("media-media-muted", ', { usage: "media" }', "media", MUSIC, False)):
                ok, details = judge(run_case(serial, uid, name, options), usage, stream, audible)
                ok &= ready
                if not ready:
                    details.append("the media volume did not reach 0 or the alarm volume is 0")
                passed, failed = passed + ok, failed + (not ok)
                print(f"{hs.label(serial)}: {name}: {'PASS' if ok else 'FAIL'}{' (control)' if audible is False else ''}")
                for line in details:
                    print(f"    {line}")
        finally:
            hs.adb(serial, "shell", "rm", "-rf", REMOTE, check=False)
    after = volumes.current()
    restored = all(after[s][0] == volumes.saved[s][0] and after[s][3] == volumes.saved[s][3] for s in volumes.saved)
    print(f"{hs.label(serial)}: volumes restored: {'yes' if restored else 'NO'} ({volumes.describe(after)})")
    print(f"{hs.label(serial)}: {passed} PASS, {failed} FAIL")
    return failed == 0 and restored


def main(argv):
    serials = [a for a in argv if not a.startswith("--")]
    if len(serials) != 1:
        print(__doc__)
        return 2
    return 0 if run(serials[0], "--all" in argv) else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
