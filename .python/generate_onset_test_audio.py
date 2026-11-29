"""Generates the dictation onset test recordings of roadmap P13.1 and locks them.

    py .python/generate_onset_test_audio.py --kokoro <tts.kokoro.multi-lang.v1_1> --melo <tts.vits.melo.zh-en>
                                            writes the files and rewrites the lock
    py .python/generate_onset_test_audio.py --check
                                            fails when a file differs from the lock

The files live in app/src/androidTest/assets/onset-audio/ (androidTest assets, never in the plugin APK) and are locked in
locks/onset-test-audio.lock (path, SHA-256, source, license), which app/build.gradle.kts checks. Twelve short Chinese
commands whose first syllable has a weak or no initial (f, c, x, s, w, y, er, an: the words the offline dictation lost
in the maintainer's hand test of 2026-11-28, "返回测试" heard as "回测试"), each read by three voices of the plugin's own
catalog TTS models: Kokoro multi-lang v1.1 (Apache-2.0) speakers 21 and 75, MeloTTS zh-en (MIT) speaker 0. The texts are
`TEXTS` below, in file order (`onset-<voice>-<nn>.wav`, nn from 01); the device tests carry the same list.

Every file is 16 kHz mono PCM16: the synthesized speech trimmed to 10 ms before its first sample above 1 % of its peak,
normalized to a peak of -3 dBFS and padded with 0.3 s of digital silence on both sides (the speech onset of every file is
at 0.3 s). The synthesis is not bit-exact across onnxruntime builds, so --check compares the committed bytes with the
lock and never regenerates. Needs numpy and sherpa-onnx 1.13.8 (the plugin's runtime version).
"""
from __future__ import annotations

import argparse
import hashlib
import sys
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUTPUT = ROOT / "app" / "src" / "androidTest" / "assets" / "onset-audio"
LOCK = ROOT / "locks" / "onset-test-audio.lock"
FORMAT = 1
RATE = 16000
PAD_SECONDS = 0.3
PEAK = 10 ** (-3 / 20)

TEXTS = [
    "返回测试",
    "从一数到二十",
    "我想听音乐",
    "一会儿提醒我",
    "发个消息给妈妈",
    "耳机连上了吗",
    "熄灭屏幕",
    "有什么新闻",
    "安静模式",
    "搜索附近的餐厅",
    "完成了吗",
    "延长五分钟",
]
KOKORO = {"ka": 21, "kb": 75}
MELO = {"ma": 0}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write_wav(path: Path, samples) -> None:
    import numpy as np

    pcm = (np.clip(samples, -1.0, 1.0) * 32767).astype("<i2")
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(RATE)
        out.writeframes(pcm.tobytes())


def resample(samples, rate: int):
    """Kaiser-windowed sinc interpolation to 16 kHz with the low-pass at 0.45 of the lower rate."""
    import numpy as np

    if rate == RATE:
        return samples.astype(np.float32)
    ratio = RATE / rate
    cutoff = 0.45 * min(1.0, ratio)
    half = 48
    times = np.arange(int(len(samples) * ratio)) / ratio
    out = np.zeros(len(times), dtype=np.float64)
    base = np.floor(times).astype(int)
    for k in range(-half + 1, half + 1):
        index = base + k
        valid = (index >= 0) & (index < len(samples))
        x = times - index
        window = np.i0(8.0 * np.sqrt(np.clip(1 - (x / half) ** 2, 0, 1))) / np.i0(8.0)
        weight = 2 * cutoff * np.sinc(2 * cutoff * x) * window
        out[valid] += samples[index[valid]] * weight[valid]
    return out.astype(np.float32)


def shape(samples, rate: int):
    import numpy as np

    x = resample(np.asarray(samples, dtype=np.float32), rate)
    above = np.where(np.abs(x) > np.abs(x).max() * 0.01)[0]
    x = x[max(0, above[0] - RATE // 100): above[-1] + RATE // 100]
    x = x / np.abs(x).max() * PEAK
    pad = np.zeros(int(PAD_SECONDS * RATE), dtype=np.float32)
    return np.concatenate([pad, x, pad])


def generate(kokoro: Path, melo: Path) -> list[tuple[str, str, str]]:
    import sherpa_onnx

    made: list[tuple[str, str, str]] = []
    k = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(
            kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(
                model=str(kokoro / "model.onnx"), voices=str(kokoro / "voices.bin"), tokens=str(kokoro / "tokens.txt"),
                data_dir=str(kokoro / "espeak-ng-data"), lexicon=f"{kokoro / 'lexicon-us-en.txt'},{kokoro / 'lexicon-zh.txt'}",
            ),
            num_threads=4,
        ),
        rule_fsts=",".join(str(kokoro / name) for name in ("phone-zh.fst", "date-zh.fst", "number-zh.fst")),
    ))
    m = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(
            vits=sherpa_onnx.OfflineTtsVitsModelConfig(model=str(melo / "model.onnx"), lexicon=str(melo / "lexicon.txt"), tokens=str(melo / "tokens.txt")),
            num_threads=4,
        ),
        rule_fsts=",".join(str(melo / name) for name in ("phone.fst", "date.fst")),
    ))
    voices = [(name, k, sid, f"Kokoro multi-lang v1.1 (catalog tts.kokoro.multi-lang.v1_1), speaker {sid}", "Apache-2.0") for name, sid in KOKORO.items()]
    voices += [(name, m, sid, f"MeloTTS zh-en (catalog tts.vits.melo.zh-en), speaker {sid}", "MIT") for name, sid in MELO.items()]
    for voice, tts, sid, source, license in voices:
        for index, text in enumerate(TEXTS):
            audio = tts.generate(text, sid=sid, speed=1.0)
            name = f"onset-{voice}-{index + 1:02d}"
            write_wav(OUTPUT / f"{name}.wav", shape(audio.samples, audio.sample_rate))
            made.append((name, f"{source}, onset command {index + 1}", license))
    return made


def write_lock(made: list[tuple[str, str, str]]) -> None:
    text = [
        "# Dictation onset test recordings of roadmap P13.1 (androidTest assets, never in the plugin APK), checked by",
        "#   app/build.gradle.kts. Made by .python/generate_onset_test_audio.py: twelve short Chinese commands with a weak or no",
        "#   initial, synthesized by two TTS models of the plugin's catalog: Kokoro multi-lang v1.1 (Apache-2.0) and MeloTTS",
        "#   zh-en (MIT), https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models. Speech starts at 0.3 s in every file.",
        f"format={FORMAT}",
    ]
    for name, source, license in sorted(made):
        path = OUTPUT / f"{name}.wav"
        text += [
            f"{name}.path={path.relative_to(ROOT).as_posix()}",
            f"{name}.sha256={sha256(path)}",
            f"{name}.source={source}",
            f"{name}.license={license}",
        ]
    LOCK.write_text("\n".join(text) + "\n", encoding="utf-8", newline="\n")


def check() -> list[str]:
    errors = []
    entries = {}
    for line in LOCK.read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#"):
            key, _, value = line.partition("=")
            entries[key] = value
    names = sorted(key[: -len(".path")] for key in entries if key.endswith(".path"))
    listed = set()
    for name in names:
        path = ROOT / entries[f"{name}.path"]
        listed.add(path.name)
        if not path.is_file():
            errors.append(f"{name}: missing")
        elif sha256(path) != entries.get(f"{name}.sha256"):
            errors.append(f"{name}: differs from the lock")
    extra = sorted({p.name for p in OUTPUT.iterdir() if p.is_file()} - listed) if OUTPUT.is_dir() else []
    errors += [f"{name}: not in the lock" for name in extra]
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--kokoro", type=Path, help="the extracted tts.kokoro.multi-lang.v1_1 model folder")
    parser.add_argument("--melo", type=Path, help="the extracted tts.vits.melo.zh-en model folder")
    parser.add_argument("--check", action="store_true", help="compare the committed files with the lock")
    args = parser.parse_args()
    if args.check:
        errors = check()
        print("onset test audio: " + ("ok" if not errors else "; ".join(errors)))
        return 1 if errors else 0
    if args.kokoro is None or args.melo is None:
        parser.error("--kokoro and --melo are required unless --check")
    for old in OUTPUT.glob("*.wav"):
        old.unlink()
    write_lock(generate(args.kokoro, args.melo))
    print(f"wrote {len(list(OUTPUT.glob('*.wav')))} files, {sum(p.stat().st_size for p in OUTPUT.glob('*.wav'))} bytes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
