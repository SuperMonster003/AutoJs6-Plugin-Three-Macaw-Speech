# Screen-off stalls while a wake word session runs

Roadmap P15.1 (D245, D251). One user (the group's member A, vivo phone, AutoJs6 6.8.0 release build, 3-Macaw Speech
1.6.0 by the dates) reported that with the screen off and `speech.wake` running, a script that sends a broadcast every
10 seconds slowed down to one broadcast every 15 - 37 minutes, together with the host's own log; an external watchdog
app (jsPro) that runs `am force-stop org.autojs.autojs6` after 60 silent seconds did not kill AutoJs6 either. It
happened on two nights in a row and stopped for days after the user turned the wake word off, then "only more likely
with it". Stalls when switching back to AutoJs6 from the background are a different report, fixed in AutoJs6 6.8.1
(feedback-680 P4 / P14).

## Method (D251)

The maintainer decided on 2026-12-03 that AutoJs6 and its plugins stop maintenance, so the planned two or three nights
with a no-wake control night and a resident adb sampler (P15.1.2 / P15.1.3) became one minimal run: at least three
hours, screen off, not charging, wake word on, and the evidence read once afterwards.

- `tools/freeze-diagnosis/heartbeat.js` runs in AutoJs6 and appends a line every 10 s with the wall clock,
  `SystemClock.elapsedRealtime()` and `SystemClock.uptimeMillis()`, battery, charging and the wake session state.
  Between two lines the elapsed gap is real time and the uptime gap is the part the CPU was awake: a long gap with a
  short uptime part is deep sleep (normal); a long gap with a long uptime part (over 30 s) means the CPU was awake while
  the script did not run, that is AutoJs6 was frozen or stuck.
- `tools/freeze-diagnosis/freeze_probe.py start` records the settings it may change on the phone first, turns on
  AutoJs6's accessibility service (as the user had it), brings AutoJs6 to the front and starts the script through
  `RunIntentActivity`, so no process runs under instrumentation; `collect` reads, once, the heartbeat, AutoJs6's main
  thread watchdog records (`files/hang-reports/freezes.txt`: a freeze is a 1 s tick whose uptime gap is over 6 s), MIUI
  greezer history, the `device_idle` / `am_freeze` lines of the events buffer and the plugin's foreground services;
  `stop` ends the script and restores the settings. `analyze <csv>` reads a heartbeat file alone.

## Run

Redmi 22120RN86C, MIUI 14 (V14.0.4.0.TCVCNXM), Android 13; AutoJs6 6.8.1 debug 6642; 3-Macaw Speech 1.6.4 candidate
debug 209 (since 1.6.0 the only change on the wake path is 09d5108, which reports a dropped foreground service start as
a refusal). The user's other settings were copied: AutoJs6's accessibility service and its drawer's foreground service
on, the plugin's MIUI battery policy "no restrictions" (it puts the plugin on the device idle allow list, where AutoJs6
already was). `speech.wake(["小鹦小鹦"])` without `background`, started while AutoJs6 was in front; the screen was
turned off with AutoJs6 still the top app, and nobody spoke the keyword. Unplugged from 12:15:38 to 15:16:43 on
2026-12-03 (3.02 h).

| Measure | Result |
| --- | --- |
| Heartbeat lines while unplugged | 1085 |
| Interval median / min / max | 10.024 s / 10.012 s / 10.037 s |
| Gaps over 60 s | 0 (deep sleep 0, awake but not running 0) |
| CPU awake | 100 % (elapsed and uptime gaps differ by 2 ms at most) |
| Wake session | `ready` from 12:14:38 to the end, no warning, error or end |
| Device idle | the events buffer starts at 13:30:27: a maintenance window at 13:48:05, deep IDLE from 13:48:35 until power returned at 15:16:45; 528 heartbeat lines in deep IDLE, still one every 10 s |
| AutoJs6 watchdog | 0 freezes, 0 unresponsive reports, 0 restarts |
| MIUI greezer | four SCREEN OFF / ON lines (the two at 12:15:38 and 15:16:45 are the cable), no process frozen |
| Plugin services | `MicrophoneService` and `ThreeMacawSpeechService` in the foreground throughout |
| Battery | 100 % -> 96 % (about 1.3 % per hour for recording and keyword spotting) |

## Conclusion

Not reproduced. On this phone the wake word session keeps the CPU awake (the plugin records in a microphone foreground
service, and the audio server holds a wake lock for that recording), so AutoJs6's timers keep running even in deep
Doze; nothing froze AutoJs6 or the plugin. The user's pattern, AutoJs6 and the unrelated jsPro both slowed to one run
every 15 - 37 minutes and a force stop that did not land, fits a phone whose CPU sleeps between Doze maintenance windows
or a system that freezes both apps; neither happened here. The cause is more likely the vivo system's background power
policy than the plugin or AutoJs6, but without that phone this stays a guess.

What this run does not cover: a vivo / OriginOS phone; the resident wake word of the settings screen (the user may have
used it instead of, or with, `speech.wake`); AutoJs6 6.8.0 release (6640) instead of 6.8.1 debug; a whole night; a
control run without the wake word; the user's other scripts (location, Bluetooth, touch listener, Shizuku).

## Where it goes (P15.1.4)

- Plugin: nothing to fix; P15.6 can be dropped (the dispatcher decides).
- AutoJs6: nothing to register on the feedback-680 board.
- System power policy: not shown, so no documentation change for P15.5.3.
- The user can collect the same evidence on the vivo phone without a computer: run `heartbeat.js` (set `wakeKeywords`
  to their keyword and `dir` to a folder AutoJs6 may write) while AutoJs6 is in front, turn the screen off for a night,
  send back `heartbeat.csv`; `py tools/freeze-diagnosis/freeze_probe.py analyze heartbeat.csv` tells deep sleep from a
  freeze.
