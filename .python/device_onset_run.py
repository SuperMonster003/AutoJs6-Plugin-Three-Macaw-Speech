"""Device runs of roadmap P13.1 for 3-Macaw Speech: the first word of an offline dictation (DictationOnsetDeviceTest).

    py .python/device_onset_run.py file <serial> [--levels -3,-36,-40]
    py .python/device_onset_run.py session|sheet <serial> [--volume 40] [--gain -30] [--plays 12] [--delay 500] [--tag name] [--dump <dir>]

`file` recognizes the onset recordings at the given peak levels over a fixed noise floor through `recognizeFile` (with
and without the VAD) and `detectVoice`; nothing plays. `session` (a client `openSession`, the 3-Stone AI path) and
`sheet` (the voice input sheet) play the recordings through the phone speaker at MACAW_VOLUME_PERCENT (`--volume`,
raised for the run when lower and restored afterwards, as in device_host_scripts.Volume), scaled by `--gain` dB (the
speaker sits next to the microphone: -30 dB is about a talker at arm's length), `--delay` ms after the microphone's first
frame. Install first (`py .python/device_speech_run.py install <serial>`); SenseVoice and RECORD_AUDIO
are needed. The test writes one JSON object per play to the plugin's external `files/onset/results.jsonl`; this script
pulls it, prints the summary without recognized texts (the lost characters come from the reference) and deletes it.
`--dump <dir>` also pulls each play's microphone recording into <dir>.
"""
from __future__ import annotations

import argparse
import json
import os
import statistics
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import device_speech_run as run  # noqa: E402

REMOTE = f"/sdcard/Android/data/{run.PACKAGE}/files/onset"
METHODS = {"file": "fileRecognitionKeepsTheFirstWord", "session": "sessionDictationKeepsTheFirstWord", "sheet": "sheetKeepsTheFirstWord"}


def pull_results(serial: str) -> list[dict]:
    with tempfile.TemporaryDirectory() as folder:
        local = Path(folder) / "results.jsonl"
        out = subprocess.run(["adb", "-s", serial, "pull", f"{REMOTE}/results.jsonl", str(local)], capture_output=True, text=True)
        if out.returncode != 0 or not local.is_file():
            return []
        return [json.loads(line) for line in local.read_text(encoding="utf-8").splitlines() if line.strip()]


def median(values):
    values = [v for v in values if isinstance(v, (int, float))]
    return round(statistics.median(values), 1) if values else None


def summarize(rows: list[dict]) -> None:
    modes = sorted({row["mode"] for row in rows})
    for mode in modes:
        group = [row for row in rows if row["mode"] == mode]
        if mode.startswith("file"):
            for level in sorted({row["level"] for row in group}):
                part = [row for row in group if row["level"] == level]
                lost = [row for row in part if row["lost"]]
                print(f"    {mode} {level:g} dBFS: {len(part)} recordings, first word lost {len(lost)}, lost characters "
                      f"{sum(len(row['lost']) for row in part)}, mean CER {statistics.mean(row['cer'] for row in part):.3f}, "
                      f"first segment start - onset median {median([row['segmentStartMs'] for row in part])} ms")
                for row in lost:
                    print(f"        {row['recording']}: lost {row['lost']!r}")
            continue
        lost = [row for row in group if row["lost"]]
        timing = "finalAfterPlaybackMs" if mode == "session" else "resultAfterPlaybackMs"
        print(f"    {mode}: {len(group)} plays, first word lost {len(lost)}, lost characters {sum(len(row['lost']) for row in group)}, "
              f"mean CER {statistics.mean(row['cer'] for row in group):.3f}; speech peak median {median([row['speechPeakDb'] for row in group])} dBFS, "
              f"floor median {median([row['floorDb'] for row in group])} dBFS; {timing} median {median([row[timing] for row in group])} ms")
        if mode == "session":
            print(f"        ready after open median {median([row['readyAfterOpenMs'] for row in group])} ms, first audio after ready median "
                  f"{median([row['firstAudioAfterReadyMs'] for row in group])} ms, final start - onset median "
                  f"{median([row['finalStartMinusOnsetMs'] for row in group])} ms (min {min([row['finalStartMinusOnsetMs'] for row in group if row['finalStartMinusOnsetMs'] is not None], default=None)}, "
                  f"max {max([row['finalStartMinusOnsetMs'] for row in group if row['finalStartMinusOnsetMs'] is not None], default=None)})")
        else:
            print(f"        listening after open median {median([row['listeningAfterOpenMs'] for row in group])} ms, first audio before listening median "
                  f"{median([row['firstAudioBeforeListeningMs'] for row in group])} ms, result codes {sorted({row['resultCode'] for row in group})}")
        for row in lost:
            print(f"        round {row['round']} {row['recording']}: lost {row['lost']!r} (peak {row['speechPeakDb']:.1f} dBFS)")


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("mode", choices=sorted(METHODS))
    parser.add_argument("serial")
    parser.add_argument("--levels", default="-3,-36,-40")
    parser.add_argument("--volume", type=int, default=40)
    parser.add_argument("--plays", type=int, default=12)
    parser.add_argument("--delay", type=int, default=500)
    parser.add_argument("--gain", type=float, default=0.0, help="dB applied to the played recordings")
    parser.add_argument("--tag", default="run")
    parser.add_argument("--dump", type=Path)
    args = parser.parse_args(argv)
    run.adb(args.serial, "shell", "rm", "-rf", REMOTE, check=False)
    arguments = ["macawOnset=true", f"macawOnsetTag={args.tag}"]
    if args.mode == "file":
        arguments.append(f"macawOnsetLevels={args.levels}")
        ok = run.run_test(args.serial, f"DictationOnsetDeviceTest#{METHODS[args.mode]}", arguments)
    else:
        os.environ["MACAW_VOLUME_PERCENT"] = str(args.volume)
        import device_host_scripts as host  # noqa: E402

        arguments += ["macawOnsetAcoustic=true", f"macawOnsetPlays={args.plays}", f"macawOnsetDelay={args.delay}", f"macawOnsetGain={args.gain:g}"]
        if args.dump:
            arguments.append("macawOnsetDump=true")
        with host.Volume(args.serial) as volume:
            print(f"{run.label(args.serial)}: {volume.describe()}")
            ok = run.run_test(args.serial, f"DictationOnsetDeviceTest#{METHODS[args.mode]}", arguments)
    rows = pull_results(args.serial)
    print(f"{run.label(args.serial)}: {args.mode} ({args.tag}): {len(rows)} results")
    summarize(rows)
    if args.dump:
        args.dump.mkdir(parents=True, exist_ok=True)
        subprocess.run(["adb", "-s", args.serial, "pull", REMOTE, str(args.dump)], capture_output=True)
        (args.dump / f"{args.tag}-{args.mode}-results.json").write_text(json.dumps(rows, ensure_ascii=False, indent=1), encoding="utf-8")
    run.adb(args.serial, "shell", "rm", "-rf", REMOTE, check=False)
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
