# Microphone contention with other apps

Roadmap P15.4.1 (D243, D247, D271), the evaluation gate of P15.4. Two reports from the group: while the resident wake
word or a script's `speech.wake` runs, another app records nothing; and when another app records first, `speech.listen`
fails with a code that does not say why. This report answers what another app hears while the plugin holds the
microphone, what the plugin reports when another app records, and whether the system's recording callback and the
active recording configurations show another app's session appear and disappear within one second, apart from the
plugin's own sessions. Measured on 2026-12-03 with the debug build of 1.7.0 (build 215).

## Method

- `py .python/device_mic_contention.py probe <serial>` installs the debug build and the test APK, prints the device
  state and runs `MicrophoneContentionProbeTest#probe` (`macawContention=true`). The test APK's
  `RivalRecorderActivity` records as another app (its own UID, a visible activity, 16 kHz mono `MIC`) and reports the
  share of non-zero samples, the peak and its own `isClientSilenced`. Five steps:
  1. A background wake session (`speech.wake` with `background`) records; the rival records 5 times for 6 s each.
     Recorded: the rival's audio, the plugin's own silenced flag during and after, and the wake events.
  2. Detection while the plugin records: the rival starts and stops 20 times; a recording callback
     (`AudioManager.registerAudioRecordingCallback`) and a 10 ms poll of `getActiveRecordingConfigurations` time the
     appearance and the disappearance of a session that is not the plugin's own. Own sessions are known by
     `clientAudioSessionId`, which the configurations of other apps keep (the client UID and package are hidden).
  3. Detection while the plugin is idle: the same 20 cycles without a plugin session.
  4. The rival records first, then `speech.listen` (4 s) and a background `speech.wake` (4 s) open.
  5. A `speech.listen` is ready, then the rival starts.
- `py .python/device_mic_contention.py hold <serial> <seconds> [--resident]` keeps a background wake session (or the
  resident wake word) recording while a real app records from outside, and prints the timeline of foreign sessions and
  of the plugin's silenced flag. The real apps were the voice input of two input methods, started with `input tap` on
  their microphone keys only; nothing answered a dialog. The recorder app found on the XQ-AT72 (Easy Voice Recorder
  Pro) asked for a purchase and was not used.
- Emulators: the API 27 emulator for the rule of Android 9 and earlier (one app records at a time), the API 33 emulator
  for the rule of Android 10 and later (by priority; the losing app reads silence). Their microphone input is the host's
  silent device or a synthetic tone, so the non-zero shares there say nothing about speech.

## Results

| Device | Rival while the plugin records | Plugin while the rival records | Callback appear / gone, max | Poll appear / gone, max | Own sessions mistaken |
|---|---|---|---|---|---|
| XQ-AT72 (QV710AF65F, Android 12) | 5 / 5 non-silent (96 - 97 % non-zero) | silenced, `warning PERMISSION_DENIED` | 2 / 4 ms recording, 3 / 5 ms idle | 20 / 22 ms, 21 / 19 ms | 0 |
| Xiaomi Pad (968e9f18, Android 15, HyperOS) | 5 / 5 non-silent (91 - 93 %) | silenced, `warning PERMISSION_DENIED` | 25 / 8 ms, 16 / 12 ms | 29 / 26 ms, 32 / 25 ms | 0 |
| API 33 emulator (Android 13) | 5 / 5 non-silent | silenced, `warning PERMISSION_DENIED` | 474 / 118 ms, 709 / 20 ms | 409 / 57 ms, 743 / 58 ms | 0 |
| API 27 emulator (Android 8.1) | 0 / 5: the rival's `startRecording` fails (state 1) | the wake session ends with `error ENGINE_FAILED` | not visible while recording (the rival never records); 18 / 0 ms idle | -, 44 / 84 ms idle | 0 |

Every detection run saw 20 of 20 appearances and disappearances, with no miss on any device. The order in which the
two sides start does not matter on Android 10 and later: `listen` or `wake` opened while the rival records gets `ready`
and then the same `PERMISSION_DENIED` warning, and a rival that starts during a `listen` silences it the same way.

Real apps, `hold` (the plugin's silenced flag from `getActiveRecordingConfigurations`, the foreign session's from the
same list):

| Device | Session | Real app | Foreign sessions | Foreign silenced | Plugin |
|---|---|---|---|---|---|
| XQ-AT72 | background wake | Gboard voice input | 3 (2 - 10 s each) | never | silenced during each, `warning PERMISSION_DENIED` |
| XQ-AT72 | resident wake word | Gboard voice input | 2 (6 s each) | never | silenced during each, `warning PERMISSION_DENIED` |
| Xiaomi Pad | background wake | Sogou input method voice input | 3 (4 - 5 s each) | never | silenced during each, `warning PERMISSION_DENIED` |

## Conclusions

- Android 10 and later (XQ-AT72, Xiaomi Pad, API 33): another app that starts recording while the wake word runs is
  heard; the plugin is the one silenced. The first report did not reproduce there with the test recorder and the two
  input methods; an app that checks whether the microphone is free before it starts could still refuse, which the
  automatic yielding of P15.4.4 also covers. The plugin reports the silence as `PERMISSION_DENIED` with a
  message about AutoJs6 being in the background, which is wrong here: P15.4.2 gives it its own code
  (`MICROPHONE_BUSY`, D272).
- Android 9 and earlier (API 27): the first app to record keeps the microphone. While the wake word runs another app
  cannot record at all (the first report reproduced), and a wake session opened while another app records ends with
  `ENGINE_FAILED`. The plugin cannot see the other app while it records, because the other app never gets a session;
  it sees it only while it does not record. Automatic yielding therefore works there only when a session starts or
  resumes; in the middle of a session a script has to call `pause()` (P15.4.3).
- The observation is reliable on both phones: the callback reports within 25 ms and the poll within 32 ms, 20 of 20,
  own sessions never mistaken for foreign ones. The gate of P15.4.1 passes: P15.4.4 (automatic yielding) is done, with
  the callback (no polling while idle).

## Acceptance (P15.4.2 - P15.4.4)

Plugin 1.7.0 debug build (build 216 at the time, contract of host commit 93333cd86) with its test APK, run by
`.python/device_mic_contention.py yield <serial>` (busy, script pause, yielding to the rival and to a real app) and
`.python/device_mic_contention.py resident <serial>` (the same for the resident wake word). The rival is the
`RivalRecorderActivity` of the test APK; "non-silent" means more than 80% non-zero samples and no
`isClientSilenced`. The real app is the voice input of the input method, opened from the settings search field with
`am start` and started and stopped by tapping the voice key with `input tap`.

| Check | Xiaomi Pad (968e9f18, HyperOS, Android 15, Sogou) | Sony XQ-AT72 (QV710AF65F, Android 12, Gboard) |
| --- | --- | --- |
| Busy at start, `listen` / foreground wake / background wake with call version 3 | `warning MICROPHONE_BUSY`, rival 92% - 94% non-zero | `warning MICROPHONE_BUSY`, rival 97% - 98% non-zero |
| Busy at start, call version 1 (old host) | `PERMISSION_DENIED` as in 1.6.x (the JVM table checks that the message names the other app) | same |
| Busy in progress (rival starts after the session) | same as at start, rival 94% | same as at start, rival 97% - 98% |
| Script `pause()` of a wake session | own recording gone after 102 ms, 0 plugin lines in `dumpsys audio` while paused, rival 91%, `resume()` hits again | gone after 47 ms, 1 plugin line in `dumpsys audio` before and 0 while paused, rival 96%, hits again |
| Background wake yields to the rival, 5 cycles | 5 / 5 non-silent, resume after 2005 - 2011 ms, wake word hits every time | 5 / 5 non-silent (97%), resume after 2020 - 2036 ms, hits every time |
| Background wake yields to the real app, 5 cycles | 5 / 5 recording not silenced (about 6.2 s each), resume after 1988 - 2006 ms, hits every time | 5 / 5 (about 6.2 s each), resume after 1993 - 2008 ms, hits every time |
| `speech.resident.pause()` | own recording gone after 207 ms, rival 92%, hits after `resume()` | gone after 20 ms, rival 98%, hits after `resume()` |
| Resident wake word yields to the rival, 5 cycles | 5 / 5, resume after 2019 - 2025 ms | 5 / 5, resume after 2029 - 2045 ms |
| Resident wake word yields to the real app, 5 cycles | 5 / 5, resume after 2023 - 2041 ms | 5 / 5, resume after 1991 - 2062 ms |

Notes:

- The first voice input of Sogou after an install twice did not start within 8 s of the tap, also with the wake word
  off, and the later ones did; Gboard started at once (warm-up 2.2 s of recording). The real-app tests therefore run
  one uncounted warm-up input first, while the plugin does not record; its result is printed but not counted.
- Resuming takes about 2 s on both devices: the 2000 ms debounce of D276 plus one poll of the recording callback.
- Old host (call version 1 or 2): the codes of 1.6.x stay, only the message says that another app records; automatic
  yielding of the resident wake word works with any host because the plugin does it alone.

### Idle cost of automatic yielding

Xiaomi Pad (968e9f18), resident wake word on with power saving, screen off, 30 minutes per run, the same device and
build, first with automatic yielding off and then on (`py .python/device_resident_run.py battery 968e9f18 30 on
--auto-yield off|on`):

| Automatic yielding | Plugin CPU | MacawMicrophone | MacawAsr | Voice gate |
| --- | --- | --- | --- | --- |
| off | 79.1 s | 51.0 s | 27.1 s | 46 openings, 187 s of 1800 s decoded |
| on | 79.7 s | 63.5 s | 15.3 s | 3 openings, 11 s of 1800 s decoded |

- The difference is +0.6 s (+0.8%) in 30 minutes, no visible rise. Both runs ended with the service in the foreground
  and the recording live (not silenced).
- The split between the two busiest threads follows the voice gate (the room sound differed between the runs). The
  recording watcher adds no thread: its callback runs on the main thread only when a recording starts or stops, and
  no other app recorded during the runs.
- The Xiaomi Pad gives no mAh estimate, so plugin CPU time is the measure. The P8.1.5 figures (17.1 mAh, 234.9 s) come
  from the XQ-DQ72 in another room and are not comparable; the same-device pair above is the check.
