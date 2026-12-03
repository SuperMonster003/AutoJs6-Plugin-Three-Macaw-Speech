# Timestamps of the speech recognizers

Roadmap P15.3.1 (D244). Measured on 2026-12-03 on a PC with the Python package of sherpa-onnx 1.13.8, the version and C++
core of the plugin's AAR, by `py .python/probe_asr_timestamps.py --models <dir> --fetch` (the script documents the
method; its output is the source of every cell below). Every `asr` model of `app/src/main/assets/catalog/catalog-v3.json`
was downloaded from the catalog's mirror or upstream archive and checked against the catalog's SHA-256, then configured
as `SherpaEngines` configures it: 16 kHz, 80 mel bins, 2 threads, greedy search, endpointing off, SenseVoice with inverse
text normalization and automatic language. Streaming models were fed as `StreamingDictation` feeds them (512-sample
windows, a decode every 8 windows, 0.4 s of zeros before the result). The Kotlin classes of the AAR carry the same
fields as the Python results: `OfflineRecognizerResult(text, tokens, timestamps, lang, emotion, event, durations)` and
`OnlineRecognizerResult(text, tokens, timestamps, ysProbs)` (no `start_time`). The device runs on the Kotlin binding are
P15.3.4.

## Coverage

The catalog has nine recognizers of three classes: seven streaming zipformer transducers (`online-transducer`), one
SenseVoice (`sense-voice`) and one NeMo transducer (`offline-transducer`). It has no paraformer, whisper, moonshine or CTC
recognizer, and `SherpaEngines` builds none, so those classes have no row; a catalog version that adds one measures it
here first (a model without timestamps is handled by the warning of P15.3.2).

Recordings: `en` (LibriSpeech, 6.6 s), `zh` (5.1 s) and `mixed` (`mixed-zh-en`, 10.1 s) of `test-audio`; `langzh`
(`language-zh`, 9.6 s, Kokoro) and `ru` (`language-ru`, 8.0 s, Piper) of `analysis-audio`; `es`, `fr` and `ko` (5.3 -
6.5 s) synthesized by the script with the catalog voices `tts.vits.piper.es-es-davefx-medium.int8`,
`tts.vits.piper.fr-fr-siwis-medium.int8` and `tts.vits.mimic3.ko-ko-kss-low` (not committed: the synthesis is not
bit-exact across onnxruntime builds). Speech onset and end: first and last 10 ms frame whose RMS reaches 20 % of the
95th percentile of the recording.

## Results

Tokens / timestamps / durations: counts of the result (every recording of the model; equal counts mean one timestamp per
token). Step: the smallest gap between two timestamps (the output frame of the model). First - onset and last - end: the
first timestamp minus the speech onset and the last timestamp minus the speech end, per recording in the order given.
1 s in front: how far the first timestamp moves when 1 s of silence is put in front of the recording. Chunk: 10 ms
frames to the first ready chunk and between chunks (streaming only).

| Model | Class (runtime type) | Recordings | Tokens = timestamps | Durations | Monotonic | Step (s) | First - onset (s) | Last - end (s) | 1 s in front (s) | Chunk (frames) |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `asr.zipformer-streaming.zh-en.2023-02-20.int8` | online-transducer (zipformer) | en, zh, mixed | yes (40, 18, 23) | none | yes | 0.04 | +0.23, +0.09, -0.07 | +0.38, +0.14, +0.09 | 0.64, 0.96, 0.96 | 41 / 32 |
| `asr.zipformer-streaming.zh.2025-06-30.int8` | online-transducer (zipformer2) | zh, langzh | yes (21, 33) | none | yes | 0.04 | +0.09, +0.12 | +0.14, -0.01 | 0.96, 0.96 | 47 / 32 |
| `asr.zipformer-streaming.en.2023-06-26.int8` | online-transducer (zipformer2) | en | yes (39) | none | yes | 0.04 | +0.27 | +0.54 | 1.00 | 47 / 32 |
| `asr.zipformer-streaming.ar-en-id-ja-ru-th-vi-zh.2025-02-10.int8` | online-transducer (zipformer2) | en, zh, ru | yes (38, 18, 30) | none | yes | 0.04 | -0.09, +0.13, -0.14 | +0.54, +0.14, +0.33 | 0.96, 0.92, 0.96 | 47 / 32 |
| `asr.zipformer-streaming.fr.2023-04-14.int8` | online-transducer (zipformer) | fr | yes (31) | none | yes | 0.04 | -0.02 | +0.32 | 1.28 | 41 / 32 |
| `asr.zipformer-streaming.ko.2024-06-16.int8` | online-transducer (zipformer) | ko | yes (24) | none | yes | 0.04 | +0.19 | +0.19 | 1.12 | 41 / 32 |
| `asr.zipformer-streaming.ru.2025-08-16.int8` | online-transducer (zipformer2) | ru | yes (40) | none | yes | 0.04 | -0.46 | +0.17 | 1.28 | 79 / 64 |
| `asr.sense-voice.zh-en-ja-ko-yue.2024-07-17.int8` | sense-voice | zh, en, mixed, ko, langzh | yes (20, 27, 21, 19, 37) | none | yes | 0.06 | -0.21, -0.05, -0.17, -0.01, -0.04 | +0.04, +0.62, +0.23, +0.63, +0.61 | 0.96, 0.96, 1.02, 1.02, 1.02 | - |
| `asr.nemo-transducer.es.2026-05-03.int8` | offline-transducer (nemo_transducer) | es, en | yes (25, 60) | none | yes | 0.08 | -0.36, -0.25 | +0.77, +0.10 | 0.96, 0.80 | - |

The `en` recording is out of language for the NeMo Spanish model (its text is wrong), and `fr` gives no token at all
on `en`; both were run only to see that a wrong or empty text still has a timestamp per token (it does, and an empty
result has neither).

## What the engine gives

- Every recognizer of the catalog gives timestamps, one per token, in seconds. They are start times only (the frame at
  which the token was emitted): `durations` is empty for every model, so an end time has to be inferred (the next
  token's start, or the end of the segment for the last one).
- The timestamps never decrease within one result (all 19 runs).
- Offline models (SenseVoice, NeMo): the timestamps count from the first sample given to the stream. With 1 s of
  silence in front they move by 0.96 - 1.02 s (one output frame of rounding); NeMo on the out-of-language `en` moved by
  0.80 s because its tokens changed. So the session time of a token is the start of the audio that was decoded (the
  segment start minus the pre-roll the plugin puts in front, D232) plus the timestamp.
- Streaming models: the timestamps count from the last `reset()` of the stream (or its creation), and the reset point is
  the number of `decode()` calls before the reset times the chunk shift (32 frames of 10 ms, 64 for the Russian model).
  Every streaming model was checked over two to four recordings in one stream with a reset after each:
  `get_result_all().start_time` of the Python binding equals decodes x shift in every case. The Kotlin binding has no
  `start_time`, so the plugin has to count its decodes and measure the shift once per loaded model (feed 10 ms of zeros
  until `isReady`, decode, count frames until the next `isReady`), as the script does.
- After a reset, the frames of the previous utterance's tail that were not yet decoded come first, so the first token of
  the next utterance can be stamped before the audio of that utterance starts (measured: -0.22 s from the start of the
  next recording) or a little after. Timestamps have to be clamped to the segment.
- The 1 s in front column of the streaming models (0.64 - 1.28 s instead of 1.00 s) shows that the emitted frame depends
  on where the chunk boundaries fall: the same tokens in the same audio may move by up to about 0.3 s. A recording
  after a reset was stamped -0.03 to +0.34 s off its stamps alone.
- Accuracy against the speech onset: SenseVoice stamps the first token 0 - 0.2 s early; the streaming models mostly 0.1
  - 0.3 s late; NeMo 0.25 - 0.36 s early. The last token (often a punctuation mark for SenseVoice and NeMo, which put the
  final mark at the end of the audio) lands up to 0.8 s after the speech ends. The Russian streaming model stamps its
  first word at 0.0 s whatever the onset (0.46 s here; 1.28 s with 1 s of silence in front). Timestamps are good enough
  for subtitles and for finding a word, not for cutting audio at a word boundary.

## Token shapes

- BPE models (every transducer, and the English part of SenseVoice) mark the start of a word with a leading space in the
  token (`" early"`, `"night"`, `"fall"`); the multilingual and zh-en streaming models also emit a lone `" "` token
  before some words. A word is the run of tokens from one leading space to the next.
- Chinese (CJK) text is one character per token. Digits can be split (SenseVoice: `"2"`, `"0"` for 20). Korean is
  split by spaces like English, with subword tokens that have no leading space (`" 오늘"`, `"은"`).
- SenseVoice and NeMo emit punctuation as tokens of their own (full-width marks such as U+FF0C and U+3002 from SenseVoice,
  ASCII from NeMo); the streaming models emit none (the Korean model emits `"."`). The special tags of SenseVoice
  (language, emotion, event) are not tokens. The tokens of SenseVoice joined give its text after inverse text
  normalization.
- The plugin changes the text after the engine (`SpeechText`): white space is trimmed and collapsed, punctuation is
  removed when `punctuation: false`, and on final results a punctuation model may add marks (`ct-transformer`) or also
  change case (the English `cnn-bilstm` model). Words have to be aligned with the final text by letters and digits,
  ignoring case and punctuation, not copied from the tokens.

## Observed in passing (not part of P15.3)

A stream reused after `reset()` keeps the encoder state of the previous utterance: on the second recording of a chain
the multilingual model lost a phrase and wrote `SIR` (`SIR第二种叫与欧维斯欧维是什么意思` instead of
`这是第一种第二种叫嗯与欧维是什么意思`) and the zh model added a leading `啊`. This is how `StreamingDictation` uses the
stream today; the timestamps above follow it as it is.
