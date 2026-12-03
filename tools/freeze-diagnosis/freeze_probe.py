"""Freeze probe for the screen-off "AutoJs6 stalls while a wake word session runs" report (roadmap P15.1, D251).

    py tools/freeze-diagnosis/freeze_probe.py start <serial> [--hours 4] [--wake KEYWORD] [--accessibility]
    py tools/freeze-diagnosis/freeze_probe.py snapshot <serial>
    py tools/freeze-diagnosis/freeze_probe.py collect <serial> --out DIR
    py tools/freeze-diagnosis/freeze_probe.py stop <serial>
    py tools/freeze-diagnosis/freeze_probe.py analyze <heartbeat.csv> [--start-wall MILLIS]

`start` records the settings it may change (on the device, next to the heartbeat), optionally turns on AutoJs6's
accessibility service, brings AutoJs6 to the front and runs `heartbeat.js` through RunIntentActivity, so every process
keeps its real state (no instrumentation). Nothing samples the phone while the test runs: unplug USB and leave the
screen off. Afterwards `collect` pulls the heartbeat and reads, once, what the system kept: the host watchdog's freeze
records (`files/hang-reports/freezes.txt`, debuggable host only, through run-as), MIUI greezer history, the events
buffer (device_idle, am_freeze), the plugin's foreground service. `stop` ends the heartbeat and restores the settings.
`analyze` reads a heartbeat CSV alone, for example one a user collected with `heartbeat.js`.
Output: one line per item, no logcat dump. Nothing here answers a system dialog.
"""
import argparse
import json
import re
import statistics
import subprocess
import sys
import tempfile
import time
from datetime import datetime
from pathlib import Path

HOST = "org.autojs.autojs6"
PLUGIN = "io.github.supermonster003.autojs6.plugin.three.macaw.speech"
HOST_ACCESSIBILITY = f"{HOST}/org.autojs.autojs.core.accessibility.AccessibilityServiceUsher"
REMOTE = "/sdcard/Download/autojs6-freeze-probe"
STATE = f"{REMOTE}/probe-state.json"
HERE = Path(__file__).resolve().parent
LONG_GAP_MILLIS = 60_000
AWAKE_STALL_MILLIS = 30_000


def adb(serial, *args, check=False):
    return subprocess.run(["adb", "-s", serial, *args], capture_output=True, text=True, encoding="utf-8", errors="replace",
                          check=check).stdout.strip()


def shell(serial, command):
    return adb(serial, "shell", command)


def launcher(serial):
    listed = shell(serial, f"cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER {HOST}")
    own = [line.strip() for line in listed.splitlines() if line.strip().startswith(HOST + "/") and "leakcanary" not in line]
    return own[0] if own else f"{HOST}/org.autojs.autojs.ui.splash.SplashActivity"


def version_code(serial, package):
    match = re.search(r"versionCode=(\d+)", shell(serial, f"dumpsys package {package} | grep versionCode"))
    return int(match.group(1)) if match else None


def device_settings(serial):
    return {
        "enabled_accessibility_services": shell(serial, "settings get secure enabled_accessibility_services"),
        "accessibility_enabled": shell(serial, "settings get secure accessibility_enabled"),
        "host_run_any_in_background": shell(serial, f"appops get {HOST} RUN_ANY_IN_BACKGROUND").split(";")[0],
        "plugin_run_any_in_background": shell(serial, f"appops get {PLUGIN} RUN_ANY_IN_BACKGROUND").split(";")[0],
        "host_bucket": shell(serial, f"am get-standby-bucket {HOST}"),
        "plugin_bucket": shell(serial, f"am get-standby-bucket {PLUGIN}"),
        "idle_whitelist": ",".join(line.split(",")[1] for line in shell(serial, "dumpsys deviceidle whitelist").splitlines()
                                   if HOST in line or PLUGIN in line),
    }


def process_info(serial, package):
    pid = shell(serial, f"pidof {package}")
    if not pid:
        return {"pid": None}
    info = {"pid": pid.split()[0]}
    dump = shell(serial, f"dumpsys activity processes {package}").splitlines()
    for index, line in enumerate(dump):
        if "ProcessRecord{" in line and f"{info['pid']}:{package}/" in line:
            for detail in dump[index + 1:index + 90]:
                detail = detail.strip()
                if "*APP*" in detail or "ProcessRecord{" in detail:
                    break
                for key in ("curProcState", "curAdj", "setAdj", "isFrozen", "curCapability"):
                    match = re.search(rf"\b{key}=(\S+)", detail)
                    if match and key not in info:
                        info[key] = match.group(1)
            break
    cgroup = shell(serial, f"cat /proc/{info['pid']}/cgroup")
    freezer = re.search(r"freezer:(\S+)", cgroup)
    info["freezer"] = freezer.group(1) if freezer else "-"
    status = shell(serial, f"grep -E 'State|voluntary_ctxt' /proc/{info['pid']}/status")
    info["state"] = (re.search(r"State:\s+(\S)", status) or [None, "?"])[1]
    return info


def plugin_service(serial):
    dump = shell(serial, f"dumpsys activity services {PLUGIN}")
    records = re.findall(r"ServiceRecord\{\S+ \S+ ([^}]+)\}", dump)
    foreground = re.findall(r"isForeground=(\w+)", dump)
    return {"services": ",".join(sorted(set(name.split("/")[-1] for name in records))) or "-",
            "foreground": ",".join(foreground) or "-"}


def greezer(serial):
    dump = shell(serial, "dumpsys greezer")
    if "Frozen processes" not in dump:
        return None
    frozen = (re.search(r"Frozen processes:(\[[^\]]*\])", dump) or [None, "?"])[1]
    history = []
    in_history = False
    for line in dump.splitlines():
        if line.startswith("Greezer History"):
            in_history = True
            continue
        if in_history and re.match(r"^[A-Z][A-Za-z ]+:\s*$", line):
            break
        if in_history and re.match(r"^\d{4}-\d{2}-\d{2}T", line):
            history.append(line.strip())
    return {"frozen": frozen, "history": history}


def device_idle(serial):
    return {"deep": shell(serial, "dumpsys deviceidle get deep"), "light": shell(serial, "dumpsys deviceidle get light")}


def heartbeat_age(serial):
    last = shell(serial, f"tail -n 1 {REMOTE}/heartbeat.csv")
    now = shell(serial, "date +%s%3N")
    try:
        return (int(now) - int(last.split(",")[0])) / 1000.0
    except (ValueError, IndexError):
        return None


def print_snapshot(serial):
    for package, name in ((HOST, "host"), (PLUGIN, "plugin")):
        info = process_info(serial, package)
        print(f"  {name}: " + " ".join(f"{k}={v}" for k, v in info.items()))
    service = plugin_service(serial)
    print(f"  plugin services: {service['services']} foreground={service['foreground']}")
    gz = greezer(serial)
    if gz is not None:
        print(f"  greezer frozen={gz['frozen']} history={len(gz['history'])} lines")
    idle = device_idle(serial)
    battery = shell(serial, "dumpsys battery | grep -E 'level|powered: true'").replace("\n", " ").replace("  ", " ")
    print(f"  deviceidle deep={idle['deep']} light={idle['light']}; battery {battery.strip()}")
    age = heartbeat_age(serial)
    print(f"  heartbeat last line {age:.0f} s ago" if age is not None else "  heartbeat: no file")


def cmd_start(args):
    serial = args.serial
    age = heartbeat_age(serial)
    if age is not None and age < 60 and shell(serial, f"ls {REMOTE}/heartbeat.done") != f"{REMOTE}/heartbeat.done":
        print("FAIL a heartbeat is already running; run `stop` first")
        return 1
    shell(serial, f"rm -rf {REMOTE}; mkdir -p {REMOTE}")
    state = {
        "serial": serial,
        "model": shell(serial, "getprop ro.product.model"),
        "sdk": shell(serial, "getprop ro.build.version.sdk"),
        "incremental": shell(serial, "getprop ro.build.version.incremental"),
        "host_version": version_code(serial, HOST),
        "plugin_version": version_code(serial, PLUGIN),
        "settings": device_settings(serial),
        "accessibility_changed": False,
    }
    services = [s for s in state["settings"]["enabled_accessibility_services"].split(":") if s and s != "null"]
    # The state is on the device before anything changes, so `stop` can restore it even after a failed start.
    state["accessibility_changed"] = bool(args.accessibility) and HOST_ACCESSIBILITY not in services
    config = {"dir": REMOTE, "hours": args.hours, "intervalMillis": 10000, "wakeKeywords": [args.wake] if args.wake else []}
    script = (HERE / "heartbeat.js").read_text(encoding="utf-8")
    script = re.sub(r"^var CONFIG = .*$", lambda _: "var CONFIG = " + json.dumps(config) + ";", script, count=1, flags=re.M)
    with tempfile.TemporaryDirectory() as temp:
        local = Path(temp) / "heartbeat.js"
        local.write_text(script, encoding="utf-8", newline="\n")
        adb(serial, "push", str(local), f"{REMOTE}/heartbeat.js")
        local_state = Path(temp) / "probe-state.json"
        local_state.write_text(json.dumps(state, ensure_ascii=False, indent=1), encoding="utf-8")
        adb(serial, "push", str(local_state), STATE)
    if shell(serial, f"cat {STATE}")[:1] != "{":
        print("FAIL could not store the settings on the device; nothing changed")
        return 1
    if state["accessibility_changed"]:
        shell(serial, f"settings put secure enabled_accessibility_services {':'.join(services + [HOST_ACCESSIBILITY])}")
        shell(serial, "settings put secure accessibility_enabled 1")
    shell(serial, "input keyevent KEYCODE_WAKEUP")
    shell(serial, f"am start -n {launcher(serial)}")
    time.sleep(3)
    shell(serial, f"am start -a android.intent.action.VIEW -t application/x-javascript -d file://{REMOTE}/heartbeat.js "
                  f"-n {HOST}/org.autojs.autojs.external.open.RunIntentActivity")
    meta = None
    for _ in range(15):
        time.sleep(1)
        raw = shell(serial, f"cat {REMOTE}/heartbeat.meta")
        if raw.startswith("{"):
            meta = json.loads(raw)
            break
    print(f"device: {state['model']} ({serial}, API {state['sdk']}, {state['incremental']}), host {state['host_version']}, "
          f"plugin {state['plugin_version']}")
    print("settings before: " + "; ".join(f"{k}={v}" for k, v in state["settings"].items()))
    print(f"accessibility: {'turned on for the test' if state['accessibility_changed'] else 'unchanged'}")
    if meta is None:
        print("FAIL heartbeat did not start (unlock the device? AutoJs6 all-files access?)")
        return 1
    time.sleep(25)
    rows = shell(serial, f"cat {REMOTE}/heartbeat.csv").splitlines()[1:]
    wake_state = rows[-1].split(",")[5] if rows else "?"
    ok = len(rows) >= 3 and (not args.wake or wake_state == "ready")
    print(f"{'PASS' if ok else 'FAIL'} heartbeat pid {meta['pid']}, {len(rows)} lines in 25 s, wake {wake_state}")
    print_snapshot(serial)
    return 0 if ok else 1


def parse_heartbeat(text):
    rows = []
    for line in text.splitlines():
        parts = line.strip().split(",")
        if len(parts) < 7 or not parts[0].isdigit():
            continue
        rows.append({"wall": int(parts[0]), "elapsed": int(parts[1]), "uptime": int(parts[2]), "battery": parts[3],
                     "charging": parts[4], "wake": parts[5], "hits": parts[6]})
    return rows


def analyze(rows):
    if len(rows) < 2:
        return {"lines": len(rows)}
    gaps = []
    for previous, current in zip(rows, rows[1:]):
        elapsed = current["elapsed"] - previous["elapsed"]
        uptime = current["uptime"] - previous["uptime"]
        if elapsed < 0:  # rebooted
            continue
        gaps.append({"wall": previous["wall"], "elapsed": elapsed, "uptime": uptime, "wake": current["wake"]})
    long_gaps = [g for g in gaps if g["elapsed"] > LONG_GAP_MILLIS]
    awake_stalls = [g for g in long_gaps if g["uptime"] > AWAKE_STALL_MILLIS]
    total = rows[-1]["elapsed"] - rows[0]["elapsed"]
    awake = rows[-1]["uptime"] - rows[0]["uptime"]
    wake_states = []
    for row in rows:
        if not wake_states or wake_states[-1][1] != row["wake"]:
            wake_states.append((row["wall"], row["wake"]))
    return {
        "lines": len(rows),
        "start": rows[0]["wall"],
        "end": rows[-1]["wall"],
        "hours": total / 3_600_000,
        "awake_share": awake / total if total else 0,
        "median_s": statistics.median(g["elapsed"] for g in gaps) / 1000,
        "max_s": max(g["elapsed"] for g in gaps) / 1000,
        "over_60s": len(long_gaps),
        "deep_sleep_gaps": len(long_gaps) - len(awake_stalls),
        "awake_stalls": awake_stalls,
        "longest": sorted(long_gaps, key=lambda g: -g["elapsed"])[:5],
        "battery": f"{rows[0]['battery']} -> {rows[-1]['battery']}",
        "charging_lines": sum(1 for r in rows if r["charging"] == "1"),
        "wake_states": wake_states,
    }


def clock(millis):
    return datetime.fromtimestamp(millis / 1000).strftime("%m-%d %H:%M:%S")


def summary_lines(result):
    if result.get("lines", 0) < 2:
        return [f"heartbeat: only {result.get('lines', 0)} lines"]
    lines = [
        f"heartbeat {clock(result['start'])} - {clock(result['end'])} ({result['hours']:.2f} h, {result['lines']} lines), "
        f"CPU awake {result['awake_share'] * 100:.1f} % of the time, battery {result['battery']}, "
        f"lines while charging {result['charging_lines']}",
        f"interval median {result['median_s']:.1f} s, max {result['max_s']:.0f} s, over 60 s {result['over_60s']} "
        f"(deep sleep {result['deep_sleep_gaps']}, awake but not running {len(result['awake_stalls'])})",
    ]
    for gap in result["longest"]:
        lines.append(f"  gap at {clock(gap['wall'])}: {gap['elapsed'] / 1000:.0f} s, of which awake {gap['uptime'] / 1000:.0f} s, wake {gap['wake']}")
    for gap in result["awake_stalls"][:10]:
        lines.append(f"  STALL at {clock(gap['wall'])}: {gap['elapsed'] / 1000:.0f} s, awake {gap['uptime'] / 1000:.0f} s")
    lines.append("wake states: " + ", ".join(f"{clock(t)} {s}" for t, s in result["wake_states"]))
    return lines


def cmd_analyze(args):
    rows = parse_heartbeat(Path(args.csv).read_text(encoding="utf-8", errors="replace"))
    if args.start_wall:
        rows = [r for r in rows if r["wall"] >= args.start_wall]
    for line in summary_lines(analyze(rows)):
        print(line)
    return 0


def cmd_collect(args):
    serial = args.serial
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    for name in ("heartbeat.csv", "heartbeat.meta", "heartbeat.done", "probe-state.json"):
        adb(serial, "pull", f"{REMOTE}/{name}", str(out / name))
    if not (out / "heartbeat.csv").exists():
        print("FAIL no heartbeat on the device")
        return 1
    rows = parse_heartbeat((out / "heartbeat.csv").read_text(encoding="utf-8", errors="replace"))
    result = analyze(rows)
    lines = summary_lines(result)
    start = result.get("start", 0)
    freezes = shell(serial, f"run-as {HOST} cat files/hang-reports/freezes.txt")
    if "not debuggable" in freezes or "Unknown package" in freezes:
        lines.append("host watchdog: not readable (host not debuggable)")
    else:
        records = []
        for line in freezes.splitlines():
            parts = line.split(",")
            if len(parts) >= 3 and parts[0].isdigit() and int(parts[0]) >= start:
                records.append(f"{clock(int(parts[0]))} frozen {int(parts[1]) / 1000:.0f} s, scripts {parts[2]}")
        reports = [name for name in shell(serial, f"run-as {HOST} ls files/hang-reports").split() if name.endswith(".txt")
                   and name not in ("freezes.txt", "restarts.txt")]
        restarts = shell(serial, f"run-as {HOST} cat files/hang-reports/restarts.txt")
        lines.append(f"host watchdog freezes during the test: {len(records)}" + ("" if not records else ": " + "; ".join(records[:10])))
        lines.append(f"host watchdog reports on file: {len(reports)} ({', '.join(reports[-5:]) or '-'}), "
                     f"restart records: {len([l for l in restarts.splitlines() if l.strip()])}")
    gz = greezer(serial)
    if gz is not None:
        since = datetime.fromtimestamp(start / 1000).strftime("%Y-%m-%dT%H:%M:%S") if start else ""
        recent = [line for line in gz["history"] if line[:19] >= since]
        kinds = {}
        for line in recent:
            kind = re.sub(r"[^a-zA-Z ].*$", "", line[29:].strip(" -")).strip() or "?"
            kinds[kind] = kinds.get(kind, 0) + 1
        lines.append(f"greezer frozen now {gz['frozen']}, history lines during the test {len(recent)} "
                     + (str(kinds) if kinds else ""))
        (out / "greezer-history.txt").write_text("\n".join(recent) + "\n", encoding="utf-8")
    events = shell(serial, "logcat -b events -d -v epoch | grep -E 'device_idle|am_freeze|am_unfreeze'")
    event_rows = []
    for line in events.splitlines():
        match = re.match(r"\s*(\d+)\.(\d+)", line)
        if match and int(match.group(1)) * 1000 >= start:
            event_rows.append(line.strip())
    oldest = None
    for line in shell(serial, "logcat -b events -d -v epoch | head -3").splitlines():
        match = re.match(r"\s*(\d+)\.\d+", line)
        if match:
            oldest = int(match.group(1)) * 1000
            break
    # The events buffer is small: when it starts after the test began, the first part of the test is not covered.
    coverage = "" if oldest is None else f" (buffer starts {clock(oldest)}{', after the start' if oldest > start else ''})"
    lines.append(f"events buffer: {len(event_rows)} device_idle / freeze lines during the test{coverage}")
    (out / "events.txt").write_text("\n".join(event_rows) + "\n", encoding="utf-8")
    service = plugin_service(serial)
    lines.append(f"plugin services now: {service['services']} foreground={service['foreground']}")
    (out / "summary.json").write_text(json.dumps(result, ensure_ascii=False, indent=1, default=str), encoding="utf-8")
    (out / "summary.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    for line in lines:
        print(line)
    return 0


def cmd_stop(args):
    serial = args.serial
    raw = shell(serial, f"cat {STATE}")
    state = json.loads(raw) if raw.startswith("{") else None
    shell(serial, f"touch {REMOTE}/stop")
    done = False
    for _ in range(25):
        if shell(serial, f"ls {REMOTE}/heartbeat.done") == f"{REMOTE}/heartbeat.done":
            done = True
            break
        time.sleep(1)
    print(f"{'PASS' if done else 'WARN'} heartbeat {'ended' if done else 'did not confirm the end (already ended, or AutoJs6 not running)'}")
    if state is None:
        print("WARN no recorded state on the device; nothing restored")
        return 1
    if state.get("accessibility_changed"):
        before = state["settings"]["enabled_accessibility_services"]
        shell(serial, f"settings put secure enabled_accessibility_services {before}" if before != "null"
              else "settings delete secure enabled_accessibility_services")
        shell(serial, f"settings put secure accessibility_enabled {state['settings']['accessibility_enabled']}")
    now = device_settings(serial)
    same = all(now[k] == v for k, v in state["settings"].items())
    print(f"{'PASS' if same else 'DIFF'} settings vs before: " + "; ".join(
        f"{k}={now[k]}" + ("" if now[k] == v else f" (was {v})") for k, v in state["settings"].items()))
    if not args.keep:
        shell(serial, f"rm -rf {REMOTE}")
        print(f"removed {REMOTE}")
    return 0 if same else 2


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    start = sub.add_parser("start")
    start.add_argument("serial")
    start.add_argument("--hours", type=float, default=4)
    start.add_argument("--wake", help="keyword for speech.wake (omit for no wake word session)")
    start.add_argument("--accessibility", action="store_true", help="turn on AutoJs6's accessibility service for the test")
    snapshot = sub.add_parser("snapshot")
    snapshot.add_argument("serial")
    collect = sub.add_parser("collect")
    collect.add_argument("serial")
    collect.add_argument("--out", required=True)
    stop = sub.add_parser("stop")
    stop.add_argument("serial")
    stop.add_argument("--keep", action="store_true", help="keep the files on the device")
    offline = sub.add_parser("analyze")
    offline.add_argument("csv")
    offline.add_argument("--start-wall", type=int)
    args = parser.parse_args()
    if args.command == "snapshot":
        print_snapshot(args.serial)
        return 0
    return {"start": cmd_start, "collect": cmd_collect, "stop": cmd_stop, "analyze": cmd_analyze}[args.command](args)


if __name__ == "__main__":
    sys.exit(main())
