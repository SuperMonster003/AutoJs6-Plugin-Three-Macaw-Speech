"""Microphone contention on a device (roadmap P15.4.1, the evaluation gate of P15.4): what another app hears while the
plugin holds the microphone, what the plugin reports when another app records, and whether the recording callback and
the active configurations show another app's session appear and disappear within one second.

    py .python/device_mic_contention.py probe <serial> [--runs N] [--out <file>]
    py .python/device_mic_contention.py hold <serial> <seconds> [--resident] [--out <file>]
    py .python/device_mic_contention.py summary <report.json>
    py .python/device_mic_contention.py state <serial>
    py .python/device_mic_contention.py yield <serial> [--tests busy,pause,rival,real] [--runs N] [--real-action <action> --real-tap <x>,<y> [--real-stop <x>,<y>]] [--no-install]
    py .python/device_mic_contention.py resident <serial> [--tests pause,rival,real] [--runs N] [--real-action <action> --real-tap <x>,<y> [--real-stop <x>,<y>]] [--no-install]

`probe` installs the debug build and the test APK (`adb install -r`, data and models kept), prints the device state
(versions, the default assistant, the plugin's RECORD_AUDIO), runs `MicrophoneContentionProbeTest#probe` with
`macawContention=true` (the test APK's RivalRecorderActivity records as another app, the test package gets RECORD_AUDIO
through `pm grant`), pulls `files/mic-contention/report.json` through `run-as` and prints one line per measurement.
`hold` keeps a background wake session (`--resident`: the resident wake word) for <seconds> while a real app records
from outside; it prints `READY` once the session records, then the timeline of foreign sessions and the silenced flags.
`state` prints the device state only.

Roadmap P15.4.2 - P15.4.4: `yield` runs MicrophoneYieldDeviceTest (script wake sessions: `busy` the two timings of
MICROPHONE_BUSY, `pause` the script's pause and resume, `rival` the yield to the test APK's rival, `real` the yield to the
voice input of a real input method; all four by default, `real` only with `--real-action` and `--real-tap`), `resident`
the P15.4 cases of ResidentWakeDeviceTest (the resident wake word: `pause`, `rival`, `real`). Both raise the music
volume to MACAW_VOLUME_PERCENT (70 by default, the wake word plays through the speaker) and restore it, print one line
per measurement and `--runs` sets the yields per case (5 by default). `--real-action` opens a screen with a text field
(for example com.android.settings.action.SETTINGS_SEARCH) afresh for every voice input, `--real-tap` is the voice key of
the input method on it and `--real-stop` the key that ends the voice input when it is not the voice key (Sogou shows a
voice panel with its own stop key); these keys are the only things the tests tap. Nothing here answers a dialog, changes a role or app op, or uninstalls; the plugin's
RECORD_AUDIO is granted by the maintainer. Build first:
`.\\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest`.
"""
import json
import os
import re
import subprocess
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import device_host_scripts as hs  # noqa: E402
from device_speech_run import PACKAGE, RUNNER, adb, install, label  # noqa: E402

TEST = PACKAGE + ".MicrophoneContentionProbeTest"
YIELD = PACKAGE + ".MicrophoneYieldDeviceTest"
RESIDENT = PACKAGE + ".ResidentWakeDeviceTest"

# Roadmap P15.4.2 - P15.4.4: the test methods per case, with the report each one writes (script wake sessions only).
YIELD_CASES = {
    "busy": [("microphoneBusyWhenOpenedWhileAnotherAppRecords", "yield-busy-start.json"),
             ("microphoneBusyWhenAnotherAppStartsRecording", "yield-busy-progress.json")],
    "pause": [("aScriptPauseFreesTheMicrophone", "yield-script-pause.json")],
    "rival": [("aBackgroundWakeYieldsToAnotherApp", "yield-yield-rival.json")],
    "real": [("aBackgroundWakeYieldsToARealApp", "yield-yield-real.json")],
}
RESIDENT_CASES = {
    "pause": ["aScriptPauseFreesTheMicrophone"],
    "rival": ["theResidentWakeWordYieldsToAnotherApp"],
    "real": ["theResidentWakeWordYieldsToARealApp"],
}


def state(serial):
    package = adb(serial, "shell", "dumpsys", "package", PACKAGE, check=False)
    version = re.search(r"versionName=(\S+)", package)
    code = re.search(r"versionCode=(\d+)", package)
    granted = re.search(r"android\.permission\.RECORD_AUDIO: granted=(true|false)", package)
    # The voice interaction service is the assistant on every version; `cmd role get-role-holders` is missing on API 31.
    assistant = adb(serial, "shell", "settings", "get", "secure", "voice_interaction_service", check=False).split("/")[0]
    if assistant in ("", "null"):
        assistant = "(none)"
    ime = adb(serial, "shell", "settings", "get", "secure", "default_input_method", check=False)
    print(f"{label(serial)}: plugin {version.group(1) if version else '?'} ({code.group(1) if code else '?'}), "
          f"RECORD_AUDIO {granted.group(1) if granted else '?'}, assistant {assistant.strip()}, input method {ime.strip()}")
    return granted is not None and granted.group(1) == "true"


def instrument(serial, method, arguments, timeout, test=TEST):
    command = ["shell", "am", "instrument", "-w", "-r", "-e", "class", f"{test}#{method}", "-e", "macawContention", "true"]
    for key, value in arguments:
        command += ["-e", key, str(value)]
    started = time.time()
    output = adb(serial, *command, RUNNER, check=False, timeout=timeout)
    ok = "OK (" in output and "INSTRUMENTATION_STATUS_CODE: -2" not in output
    skipped = "INSTRUMENTATION_STATUS_CODE: -3" in output or "INSTRUMENTATION_STATUS_CODE: -4" in output
    print(f"{label(serial)}: {method}: {'SKIPPED' if skipped else 'PASS' if ok else 'FAIL'} ({time.time() - started:.0f} s)")
    if not ok or skipped:
        for match in re.finditer(r"INSTRUMENTATION_STATUS: stack=(.+?)(?:\n\S|\Z)", output, re.S):
            print("    " + match.group(1).strip().splitlines()[0][:400])
    return ok and not skipped


def pull(serial, name, out):
    data = subprocess.run(["adb", "-s", serial, "exec-out", "run-as", PACKAGE, "cat", f"files/mic-contention/{name}"],
                          capture_output=True).stdout
    text = data.decode("utf-8", errors="replace")
    try:
        report = json.loads(text)
    except ValueError:
        raise SystemExit(f"{label(serial)}: no {name} ({text[:200].strip()})")
    if out:
        Path(out).write_text(json.dumps(report, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"    saved {out}")
    return report


def rival_line(rival):
    if not rival:
        return "-"
    if rival.get("missing"):
        return "rival: no result"
    parts = [f"nonZero {rival.get('nonZeroPercent')}%", f"peak {rival.get('peak')}"]
    if rival.get("silencedChecks"):
        parts.append(f"silenced {rival.get('silencedSeen')}/{rival.get('silencedChecks')}")
    if rival.get("failure"):
        parts.insert(0, "FAILED " + rival["failure"])
    return "rival: " + ", ".join(parts)


def events_line(events):
    names = []
    for event in events or []:
        words = event.split(" ")
        # "<ms> <type> [code] [reason] [(message)]" without the time and the message
        name = " ".join(word for word in words[1:4] if not word.startswith("("))
        if not names or names[-1] != name:
            names.append(name)
    return ", ".join(names) or "(none)"


def detection_line(name, detection):
    if not detection:
        return f"    {name}: -"
    keys = ["callbackAppear", "callbackGone", "pollAppear", "pollGone"]
    parts = []
    for key in keys:
        parts.append(f"{key} misses {detection.get(key + 'Misses')} max {detection.get(key + 'MaxMs', '-')} ms median {detection.get(key + 'MedianMs', '-')} ms")
    return (f"    {name}: rival reported {detection.get('reported')}/{detection.get('runs')}, own collisions {detection.get('ownCollisions')}, "
            f"foreign cycles {detection.get('foreignCycles')}, callback registered {detection.get('callbackRegistered')}\n        " + "\n        ".join(parts))


def summary(report):
    print(f"    API {report.get('sdk')} {report.get('manufacturer', '')} {report.get('model', '')}, baseline sessions {report.get('baselineSessions')}")
    wake = report.get("wakeHeld") or {}
    if "thrown" in wake:
        print(f"    wake held: open threw {wake['thrown'][:200]}")
    else:
        print(f"    wake held: own sessions {wake.get('ownSessions')} -> {wake.get('ownSessionsAfter')}")
        for index, run in enumerate(wake.get("contention", []), 1):
            print(f"      run {index}: {rival_line(run)}; own silenced during {run.get('ownSilencedDuring')}, after {run.get('ownSilencedAfter')}; "
                  f"wake events {events_line(run.get('wakeEvents'))}")
        print(detection_line("detection while the plugin records", wake.get("detection")))
    print(detection_line("detection while the plugin is idle", report.get("idleDetection")))
    first = report.get("rivalFirst") or {}
    listen = first.get("listen") or {}
    print(f"    listen opened while the rival records: {listen.get('thrown') or events_line(listen.get('events'))}; {rival_line(first.get('listenRival'))}")
    wake_first = first.get("wake") or {}
    print(f"    wake opened while the rival records: {wake_first.get('thrown') or events_line(wake_first.get('events'))}; {rival_line(first.get('wakeRival'))}")
    progress = report.get("listenInProgress") or {}
    print(f"    rival starts during a listen: {progress.get('thrown') or events_line(progress.get('events'))}; {rival_line(progress.get('rival'))}")


def hold_summary(report):
    own = set(report.get("ownSessions") or [])
    baseline = set(report.get("baselineSessions") or [])
    print(f"    hold ({'resident' if report.get('resident') else 'background wake'}): own sessions {sorted(own)}, baseline {sorted(baseline)}")
    foreign = {}
    own_silenced = []
    for entry in report.get("timeline", []):
        match = re.match(r"(-?\d+) sessions=\[(.*?)\] silenced=\[(.*?)\]", entry)
        if not match:
            continue
        at = int(match.group(1))
        sessions = {int(item) for item in match.group(2).split(",") if item.strip()}
        silenced = {int(item) for item in match.group(3).split(",") if item.strip()}
        for session in sessions - own - baseline:
            info = foreign.setdefault(session, {"first": at, "last": at, "silenced": False})
            info["last"] = at
            info["silenced"] = info["silenced"] or session in silenced
        if own & silenced:
            own_silenced.append(at)
        for session, info in foreign.items():
            if session not in sessions and info.get("gone") is None and info["last"] < at:
                info["gone"] = at
    for session, info in sorted(foreign.items()):
        print(f"      foreign session {session}: from {info['first']} ms to {info.get('gone', '?')} ms, silenced {info['silenced']}")
    print(f"      own silenced at {len(own_silenced)} snapshots; wake events {events_line(report.get('wakeEvents'))}")


def busy_summary(report):
    print(f"    API {report.get('sdk')} {report.get('manufacturer', '')} {report.get('model', '')}, baseline foreign {report.get('baselineForeign')}")
    for key in ("listenV3", "listenV1", "foregroundWakeV3", "backgroundWakeV3"):
        entry = report.get(key) or {}
        print(f"      {key}: busy {entry.get('busy')} ({entry.get('busyType')}), codes {entry.get('codes')}; {rival_line(entry.get('rival'))}; "
              f"events {events_line(entry.get('events'))}")


def pause_summary(report):
    keys = ["pauseAnswered", "pausedEvent", "ownBefore", "ownGone", "ownGoneMillis", "rivalHeard", "pausedHits", "busyWhilePaused",
            "resumedEvent", "ownBack", "plays", "callsAfterEnd"]
    print("    " + ", ".join(f"{key} {report.get(key)}" for key in keys))
    for name in ("dumpsysBefore", "dumpsysPaused"):
        dump = report.get(name) or {}
        print(f"      {name}: found {dump.get('found')}, active {dump.get('active')}, lines {len(dump.get('lines') or [])}")
    print(f"      {rival_line(report.get('rival'))}; events {events_line(report.get('events'))}")


def cycles_summary(report):
    print(f"    API {report.get('sdk')} {report.get('manufacturer', '')} {report.get('model', '')}, baseline foreign {report.get('baselineForeign')}, "
          f"MICROPHONE_BUSY {report.get('busy')}")
    warm_up = report.get("warmUp")
    if warm_up:
        print(f"      warm-up (not counted, wake off): real {warm_up.get('recordedMillis')} ms" + (f", FAILED {warm_up['failure']}" if warm_up.get("failure") else ""))
    for index, cycle in enumerate(report.get("cycles") or [], 1):
        real = cycle.get("real") or {}
        other = (f"real {real.get('recordedMillis')} ms, silenced {real.get('silenced')}" + (f", FAILED {real['failure']}" if real.get("failure") else "")
                 if real else rival_line(cycle.get("rival")))
        print(f"      cycle {index}: yielded {cycle.get('yielded')}, own gone {cycle.get('ownGone')}, heard {cycle.get('heard')}, "
              f"resume {cycle.get('resumeMillis')} ms, plays {cycle.get('plays')}; {other}")


def cases(argv, known):
    chosen = argv[argv.index("--tests") + 1].split(",") if "--tests" in argv else list(known)
    unknown = [case for case in chosen if case not in known]
    if unknown:
        raise SystemExit(f"unknown cases {unknown}; known: {', '.join(known)}")
    return chosen


def real_arguments(argv):
    """`--real-action` / `--real-tap` / `--real-stop` as instrumentation arguments; empty without the first two."""
    if "--real-action" not in argv or "--real-tap" not in argv:
        return []
    arguments = [("macawRealAction", argv[argv.index("--real-action") + 1]), ("macawRealTap", argv[argv.index("--real-tap") + 1])]
    if "--real-stop" in argv:
        arguments.append(("macawRealStop", argv[argv.index("--real-stop") + 1]))
    return arguments


def contention_runs(serial, argv, test, methods, extra):
    """Installs unless `--no-install`, checks RECORD_AUDIO, then runs [methods] of [test] at the raised music volume."""
    if "--no-install" not in argv and not install(serial):
        return None
    if not state(serial):
        print(f"{label(serial)}: the plugin lacks RECORD_AUDIO; the maintainer grants it (device_speech_run.py grant)")
        return None
    arguments = list(extra)
    if "--runs" in argv:
        arguments.append(("macawYieldRuns", argv[argv.index("--runs") + 1]))
    adb(serial, "shell", "input", "keyevent", "KEYCODE_WAKEUP", check=False)
    os.environ.setdefault("MACAW_VOLUME_PERCENT", "70")
    results = {}
    with hs.Volume(serial) as volume:
        print(f"{label(serial)}: music {volume.describe()}")
        for method in methods:
            since = adb(serial, "shell", "date", "'+%m-%d %H:%M:%S.000'")
            results[method] = instrument(serial, method, arguments, timeout=3600, test=test)
            log = adb(serial, "logcat", "-d", "-v", "raw", "-T", since, "-s", "MacawDeviceRun:I", check=False)
            for line in log.splitlines():
                if line.startswith("resident ") and ("script pause" in line or "yield" in line):
                    print("    " + line.strip()[:600])
    return results


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    action = argv[0]
    out = argv[argv.index("--out") + 1] if "--out" in argv else None
    if action == "summary":
        report = json.loads(Path(argv[1]).read_text(encoding="utf-8"))
        hold_summary(report) if "timeline" in report else summary(report)
        return 0
    serial = argv[1]
    if action == "state":
        state(serial)
        return 0
    if action == "probe":
        runs = argv[argv.index("--runs") + 1] if "--runs" in argv else None
        if not install(serial):
            return 1
        if not state(serial):
            print(f"{label(serial)}: the plugin lacks RECORD_AUDIO; the maintainer grants it (device_speech_run.py grant)")
            return 1
        arguments = [("macawContentionRuns", runs)] if runs else []
        ok = instrument(serial, "probe", arguments, timeout=3600)
        summary(pull(serial, "report.json", out))
        return 0 if ok else 1
    if action == "hold":
        seconds = int(argv[2])
        arguments = [("macawContentionHold", seconds)]
        if "--resident" in argv:
            arguments.append(("macawContentionResident", "true"))
        since = adb(serial, "shell", "date", "'+%m-%d %H:%M:%S.000'")
        command = ["adb", "-s", serial, "shell", "am", "instrument", "-w", "-r", "-e", "class", f"{TEST}#hold", "-e", "macawContention", "true"]
        for key, value in arguments:
            command += ["-e", key, str(value)]
        process = subprocess.Popen(command + [RUNNER], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
        deadline = time.time() + 120
        while time.time() < deadline and process.poll() is None:
            log = adb(serial, "logcat", "-d", "-v", "raw", "-T", since, "-s", "MacawDeviceRun:I", check=False)
            if "contention hold ready" in log:
                print("READY " + next(line for line in log.splitlines() if "contention hold ready" in line).strip(), flush=True)
                break
            time.sleep(1)
        output = process.communicate(timeout=seconds + 300)[0]
        ok = "OK (" in output and "INSTRUMENTATION_STATUS_CODE: -2" not in output
        print(f"{label(serial)}: hold: {'PASS' if ok else 'FAIL'}")
        hold_summary(pull(serial, "hold.json", out))
        return 0 if ok else 1
    if action == "yield":
        chosen = cases(argv, YIELD_CASES)
        real = real_arguments(argv)
        if "real" in chosen and not real:
            if "--tests" in argv:
                raise SystemExit("the case real needs --real-action and --real-tap")
            chosen.remove("real")
        pairs = [pair for case in chosen for pair in YIELD_CASES[case]]
        results = contention_runs(serial, argv, YIELD, [method for method, _ in pairs], real)
        if results is None:
            return 1
        for method, name in pairs:
            report = pull(serial, name, None)
            print(f"  {method}: {'PASS' if results[method] else 'FAIL'}")
            if "cycles" in report:
                cycles_summary(report)
            elif "pausedEvent" in report:
                pause_summary(report)
            else:
                busy_summary(report)
        return 0 if all(results.values()) else 1
    if action == "resident":
        chosen = cases(argv, RESIDENT_CASES)
        real = real_arguments(argv)
        if "real" in chosen and not real:
            if "--tests" in argv:
                raise SystemExit("the case real needs --real-action and --real-tap")
            chosen.remove("real")
        methods = [method for case in chosen for method in RESIDENT_CASES[case]]
        results = contention_runs(serial, argv, RESIDENT, methods, [("macawResident", "true"), *real])
        if results is None:
            return 1
        return 0 if all(results.values()) else 1
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
