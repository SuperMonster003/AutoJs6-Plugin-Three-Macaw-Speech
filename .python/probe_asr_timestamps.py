"""Measures the tokens and timestamps of every recognizer of the bundled catalog (roadmap P15.3.1, D244).

    py .python/probe_asr_timestamps.py --models <dir> [--fetch] [--json <report.json>]

--models holds one folder per catalog model id (the plugin's layout). --fetch first downloads the missing asr models and
the three vits voices that synthesize the es / fr / ko recordings, from the catalog's mirror or upstream archive, and
checks the SHA-256 of every file. Recordings: en, zh and mixed-zh-en of test-audio and language-zh / language-ru of
analysis-audio (androidTest assets); es, fr and ko are synthesized with the catalog voices into <models>/_synth with
0.5 s of silence on each side (not bit-exact across onnxruntime builds, so they are not committed).

Every model is configured as SherpaEngines configures it (16 kHz, 80 mel bins, 2 threads, greedy search, endpointing
off; SenseVoice with inverse text normalization and automatic language). Streaming models are fed like
StreamingDictation feeds them: 512-sample windows, a decode every 8 windows, 0.4 s of zeros at the end, then a result.
Printed per model and recording: token / timestamp / duration counts, monotony, the smallest step, the first and last
timestamp against the energy onset and end of the recording, and the shift of the first timestamp when 1 s of silence
is put in front. Streaming models also print their chunk shift and check that after reset() the timestamps count from
the reset point, which is decodes x chunk shift (get_result_all().start_time of the Python binding; the Kotlin binding
has no start_time). docs/development/asr-timestamps.md is written from this output.
Needs numpy, soundfile and sherpa-onnx 1.13.8 (the plugin's runtime version).
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import sys
import tarfile
import urllib.request
from pathlib import Path

import numpy as np
import sherpa_onnx
import soundfile

ROOT = Path(__file__).resolve().parent.parent
CATALOG = ROOT / "app" / "src" / "main" / "assets" / "catalog" / "catalog-v3.json"
TEST_AUDIO = ROOT / "app" / "src" / "androidTest" / "assets" / "test-audio"
ANALYSIS_AUDIO = ROOT / "app" / "src" / "androidTest" / "assets" / "analysis-audio"
RATE = 16000
WINDOW = 512
DECODE_WINDOWS = 8
TAIL = np.zeros(int(0.4 * RATE), dtype=np.float32)
VOICES = {
    "es": ("tts.vits.piper.es-es-davefx-medium.int8", "es_ES-davefx-medium.onnx",
           "Hola, hoy hace buen tiempo. Vamos a dar un paseo por el parque con mis amigos."),
    "fr": ("tts.vits.piper.fr-fr-siwis-medium.int8", "fr_FR-siwis-medium.onnx",
           "Bonjour, il fait beau aujourd'hui. Nous allons nous promener dans le parc avec nos amis."),
    "ko": ("tts.vits.mimic3.ko-ko-kss-low", "ko_KO-kss_low.onnx",
           "안녕하세요. 오늘은 날씨가 정말 좋습니다. 우리는 공원에서 산책을 할 거예요."),
}
# Recordings per model: the languages the model claims; models missing here get every recording.
RECORDINGS = {
    "asr.nemo-transducer.es.2026-05-03.int8": ["es", "en"],
    "asr.sense-voice.zh-en-ja-ko-yue.2024-07-17.int8": ["zh", "en", "mixed", "ko", "langzh"],
    "asr.zipformer-streaming.ar-en-id-ja-ru-th-vi-zh.2025-02-10.int8": ["en", "zh", "ru"],
    "asr.zipformer-streaming.en.2023-06-26.int8": ["en"],
    "asr.zipformer-streaming.fr.2023-04-14.int8": ["fr"],
    "asr.zipformer-streaming.ko.2024-06-16.int8": ["ko"],
    "asr.zipformer-streaming.ru.2025-08-16.int8": ["ru"],
    "asr.zipformer-streaming.zh-en.2023-02-20.int8": ["en", "zh", "mixed"],
    "asr.zipformer-streaming.zh.2025-06-30.int8": ["zh", "langzh"],
}


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def fetch(models: Path, entry: dict) -> None:
    mid, version = entry["modelId"], entry["versions"][-1]
    target = models / mid
    files = {f["path"]: f["sha256"] for f in version["files"]}
    if all((target / p).exists() for p in files):
        return
    target.mkdir(parents=True, exist_ok=True)
    source = version.get("mirror") or {"url": version["upstream"][0]["url"]}
    archive = models / Path(source["url"]).name
    if not archive.exists():
        part = archive.with_name(archive.name + ".part")
        with urllib.request.urlopen(source["url"]) as response, part.open("wb") as out:
            while chunk := response.read(1 << 20):
                out.write(chunk)
        part.replace(archive)
    members = None if version.get("mirror") else version["upstream"][0]["members"]
    with tarfile.open(archive) as tar:
        for member in tar.getmembers():
            name = member.name[2:] if member.name.startswith("./") else member.name
            wanted = name if members is None else members.get(name)
            if wanted in files:
                member.name = wanted
                tar.extract(member, target, filter="data")
    archive.unlink()
    bad = [p for p, h in files.items() if not (target / p).exists() or sha256(target / p) != h]
    if bad:
        sys.exit(f"{mid}: checksum mismatch {bad}")
    print("fetched", mid, flush=True)


def load(path: Path) -> np.ndarray:
    data, rate = soundfile.read(str(path), dtype="float32", always_2d=True)
    data = data[:, 0]
    if rate != RATE:
        n = int(round(len(data) * RATE / rate))
        data = np.interp(np.linspace(0, len(data) - 1, n), np.arange(len(data)), data).astype(np.float32)
    return data


def synthesize(models: Path, out: Path) -> None:
    out.mkdir(parents=True, exist_ok=True)
    for lang, (mid, model, text) in VOICES.items():
        if (out / f"{lang}.wav").exists():
            continue
        root = models / mid
        tts = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
            vits=sherpa_onnx.OfflineTtsVitsModelConfig(model=str(root / model), tokens=str(root / "tokens.txt"),
                                                       data_dir=str(root / "espeak-ng-data")), num_threads=2)))
        audio = tts.generate(text, sid=0, speed=1.0)
        samples = np.array(audio.samples, dtype=np.float32)
        if audio.sample_rate != RATE:
            n = int(round(len(samples) * RATE / audio.sample_rate))
            samples = np.interp(np.linspace(0, len(samples) - 1, n), np.arange(len(samples)), samples).astype(np.float32)
        pad = np.zeros(RATE // 2, dtype=np.float32)
        soundfile.write(str(out / f"{lang}.wav"), np.concatenate([pad, samples, pad]), RATE, subtype="PCM_16")


def speech_bounds(audio: np.ndarray) -> tuple[float, float]:
    """First and last 10 ms frame whose RMS reaches 20 % of the 95th percentile, in seconds (10 % takes the click
    at the start of zh.wav for speech)."""
    frames = audio[: len(audio) // 160 * 160].reshape(-1, 160)
    rms = np.sqrt((frames ** 2).mean(axis=1))
    loud = np.nonzero(rms >= 0.2 * np.percentile(rms, 95))[0]
    return float(loud[0]) / 100.0, float(loud[-1] + 1) / 100.0


class Online:
    def __init__(self, cfg: dict, root: Path):
        self.recognizer = sherpa_onnx.OnlineRecognizer.from_transducer(
            tokens=str(root / cfg["tokens"]), encoder=str(root / cfg["encoder"]), decoder=str(root / cfg["decoder"]),
            joiner=str(root / cfg["joiner"]), num_threads=2, sample_rate=RATE, feature_dim=80,
            enable_endpoint_detection=False, decoding_method="greedy_search", model_type=cfg.get("modelType", ""))
        self.first_ready, self.shift = self.calibrate()

    def calibrate(self) -> tuple[int, int]:
        """Frames of 10 ms until the first chunk is ready, and between chunks after a decode (the chunk shift)."""
        stream, counts = self.recognizer.create_stream(), []
        for _ in range(2):
            frames = 0
            while not self.recognizer.is_ready(stream):
                stream.accept_waveform(RATE, np.zeros(160, dtype=np.float32))
                frames += 1
            counts.append(frames)
            self.recognizer.decode_stream(stream)
        return counts[0], counts[1]

    def run(self, audios: list[np.ndarray]) -> list[dict]:
        """Feeds the recordings one after another into one stream, with a result and reset() after each."""
        stream, decodes, results = self.recognizer.create_stream(), 0, []
        for audio in audios:
            reset_decodes = decodes
            data = np.concatenate([audio, TAIL])
            for i, start in enumerate(range(0, len(data), WINDOW), 1):
                stream.accept_waveform(RATE, data[start:start + WINDOW])
                if i % DECODE_WINDOWS == 0 or start + WINDOW >= len(data):
                    while self.recognizer.is_ready(stream):
                        self.recognizer.decode_stream(stream)
                        decodes += 1
            r = self.recognizer.get_result_all(stream)
            results.append({"text": r.text, "tokens": list(r.tokens), "timestamps": list(r.timestamps), "durations": [],
                            "startTime": r.start_time, "resetSeconds": reset_decodes * self.shift / 100.0})
            self.recognizer.reset(stream)
        return results


class Offline:
    def __init__(self, version: dict, root: Path):
        cfg = version["runtime"]["config"]
        if version["modelType"] == "sense-voice":
            self.recognizer = sherpa_onnx.OfflineRecognizer.from_sense_voice(
                model=str(root / cfg["model"]), tokens=str(root / cfg["tokens"]), num_threads=2, use_itn=True, language="")
        else:
            self.recognizer = sherpa_onnx.OfflineRecognizer.from_transducer(
                encoder=str(root / cfg["encoder"]), decoder=str(root / cfg["decoder"]), joiner=str(root / cfg["joiner"]),
                tokens=str(root / cfg["tokens"]), num_threads=2, model_type=cfg.get("modelType") or "nemo_transducer")

    def run(self, audios: list[np.ndarray]) -> list[dict]:
        results = []
        for audio in audios:
            stream = self.recognizer.create_stream()
            stream.accept_waveform(RATE, audio)
            self.recognizer.decode_stream(stream)
            r = stream.result
            results.append({"text": r.text, "tokens": list(r.tokens), "timestamps": list(r.timestamps),
                            "durations": list(r.durations)})
        return results


def describe(result: dict, audio: np.ndarray, shifted: dict) -> dict:
    ts = [round(float(t), 3) for t in result["timestamps"]]
    onset, end = speech_bounds(audio)
    steps = sorted({round(b - a, 3) for a, b in zip(ts, ts[1:]) if b - a > 1e-6})
    first_shifted = shifted["timestamps"][0] if shifted["timestamps"] else None
    return {
        "text": result["text"],
        "tokens": len(result["tokens"]), "timestamps": len(ts), "durations": len(result["durations"]),
        "monotonic": all(b >= a for a, b in zip(ts, ts[1:])),
        "smallestStep": steps[0] if steps else None,
        "audioSeconds": round(len(audio) / RATE, 3), "speechOnset": onset, "speechEnd": end,
        "first": ts[0] if ts else None, "last": ts[-1] if ts else None,
        "firstMinusOnset": round(ts[0] - onset, 2) if ts else None, "lastMinusEnd": round(ts[-1] - end, 2) if ts else None,
        "silenceInFrontShift": round(first_shifted - ts[0], 3) if ts and first_shifted is not None else None,
        "pairs": list(zip(result["tokens"], ts)),
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--models", type=Path, required=True)
    parser.add_argument("--fetch", action="store_true")
    parser.add_argument("--json", type=Path)
    args = parser.parse_args()
    sys.stdout.reconfigure(encoding="utf-8")
    catalog = [m for m in json.loads(CATALOG.read_text(encoding="utf-8"))["models"]]
    recognizers = [m for m in catalog if m["kind"] == "asr"]
    if args.fetch:
        voices = {mid for mid, _, _ in VOICES.values()}
        for entry in recognizers + [m for m in catalog if m["modelId"] in voices]:
            fetch(args.models, entry)
    synth = args.models / "_synth"
    synthesize(args.models, synth)
    paths = {"en": TEST_AUDIO / "en.wav", "zh": TEST_AUDIO / "zh.wav", "mixed": TEST_AUDIO / "mixed-zh-en.wav",
             "langzh": ANALYSIS_AUDIO / "language-zh.wav", "ru": ANALYSIS_AUDIO / "language-ru.wav",
             **{lang: synth / f"{lang}.wav" for lang in VOICES}}
    audio = {name: load(path) for name, path in paths.items()}
    silence = np.zeros(RATE, dtype=np.float32)
    report = {}
    for entry in recognizers:
        mid, version = entry["modelId"], entry["versions"][-1]
        names = RECORDINGS.get(mid, list(audio))
        online = version["modelType"] == "online-transducer"
        engine = Online(version["runtime"]["config"], args.models / mid) if online else Offline(version, args.models / mid)
        plain = engine.run([audio[n] for n in names]) if not online else [engine.run([audio[n]])[0] for n in names]
        shifted = engine.run([np.concatenate([silence, audio[n]]) for n in names]) if not online else \
            [engine.run([np.concatenate([silence, audio[n]])])[0] for n in names]
        model = {"modelType": version["modelType"], "runtimeModelType": version["runtime"]["config"].get("modelType"),
                 "recordings": {n: describe(p, audio[n], s) for n, p, s in zip(names, plain, shifted)}}
        print(f"== {mid} ({version['modelType']})")
        if online:
            model["firstReadyFrames"], model["chunkShiftFrames"] = engine.first_ready, engine.shift
            chain = engine.run([audio[n] for n in names + names[:1]])
            model["afterReset"] = [{
                "recording": n, "startTime": round(r["startTime"], 3), "decodesTimesShift": round(r["resetSeconds"], 3),
                "match": abs(r["startTime"] - r["resetSeconds"]) < 1e-3, "sameText": r["text"] == alone["text"],
                "firstFromRecordingStart": round(float(r["timestamps"][0] + r["startTime"] - offset), 3) if r["timestamps"] else None,
            } for n, r, alone, offset in zip(names + names[:1], chain, plain + plain[:1],
                                             np.cumsum([0.0] + [(len(audio[n]) + len(TAIL)) / RATE for n in names]))]
            print(f"   first chunk after {engine.first_ready} frames, chunk shift {engine.shift} frames (10 ms)")
            for step in model["afterReset"]:
                print(f"   after reset: {step}")
        for n, d in model["recordings"].items():
            print(f"   {n:6s} tokens {d['tokens']} timestamps {d['timestamps']} durations {d['durations']}"
                  f" monotonic {d['monotonic']} step {d['smallestStep']} first {d['first']} (onset {d['speechOnset']},"
                  f" {d['firstMinusOnset']:+}) last {d['last']} (end {d['speechEnd']}, {d['lastMinusEnd']:+})"
                  f" 1 s in front {d['silenceInFrontShift']} | {d['text']}" if d["timestamps"] else
                  f"   {n:6s} no tokens | {d['text']!r}")
        report[mid] = model
    if args.json:
        args.json.write_text(json.dumps(report, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
