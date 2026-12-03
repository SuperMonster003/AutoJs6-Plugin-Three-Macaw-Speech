# Staged binary artifacts

This directory holds the exact, hash-locked binary artifacts the plugin consumes. Gradle never resolves
them from sibling repositories or from `mavenLocal()`: `app/build.gradle.kts` reads the lock files in
`../locks/` and fails configuration when a staged file is missing, extra, listed with an invalid digest
or different from its locked SHA-256.

## Host contract AARs (lock `../locks/host-api-aars.lock`)

Release artifacts of the AutoJs6 host, consumed with `implementation` because the plugin runs in its own
process and needs the AIDL stubs and constants at run time.

| File | Host module | Content | SHA-256 |
| --- | --- | --- | --- |
| `common-plugin-api.aar` | `plugin-api/common-plugin-api` | `PluginInfo`, `IPluginInfoProvider`, `PluginActions`, `PluginCapabilityKeys`, `AutoJs6HostSettingsContract`, `AutoJs6PluginSettingsTransferContract`, `PluginSettingsTransferProvider`, `SharedPreferencesSettingsTransfer`, `PluginSettingsTransferException` | `3597b6f92e3111c55d21abef04764b595fed6c9e0d854042a949651f3458c9fa` |
| `speech-api.aar` | `plugin-api/speech-api` | `ISpeechPlugin`, `ISpeechSession`, the session, wake, progress and resident observer callbacks, `SpeechPluginActions`, `SpeechPluginIds`, `SpeechContract`, `SpeechCapabilityKeys`, `SpeechLimits`, `SpeechOptionKeys`, `SpeechResultKeys`, `SpeechModelKeys`, `SpeechErrorCodes` | `f1c54fb316425ffd6a1427e407daca35ed894b27ff7db873e7582dae556e6485` |
| `plugin-tool-api.aar` | `plugin-api/plugin-tool-api` | `IPluginToolProvider`, the call and output tree callbacks, `PluginToolProviderService`, `PluginToolCall`, `PluginToolResult`, `PluginToolContract`, `PluginToolLimits`, `PluginToolNames`, `PluginToolValues`, `PluginToolErrorCodes` and the key objects | `8bce82dd2c9811fa689f6b2c7b3926262cf3a756d78569ef4b19e1af21016005` |
| `download-kit.aar` | `plugin-api/download-kit` | `DownloadStore`, `DownloadFetcher`, `DownloadRequest`, `DownloadListener`, `DownloadOutcome`, `DownloadFailure`, `DownloadFailureKind`, `DownloadMeta`, `DownloadKey`, `DownloadRetention` (the verified store and resumable fetcher of Plugin Center, shared with the official plugins) | `31d4cdd169c6d05f08066716e95307576ca4976525257dbe023802cbc5e81364` |

Provenance (2026-10-16, replaced on 2026-11-05, see "Plugin settings transfer" below): the previous `common-plugin-api.aar` was assembled with `:plugin-api:common-plugin-api:assembleRelease`
on the host snapshot `6c151c900e` (6.8.0, versionCode 5352). The module last changed at host commit `aa8ebaf72e`
and is unchanged at the roadmap baseline `33a1514b74`, so this is the byte-identical artifact that Batch Rename
stages; rebuilt next to `speech-api` it is still byte-identical. The previous `speech-api.aar` (contract version 1, roadmap
P1.1 / D21, introduced at host commit `1d6280bf8`) was assembled with `:plugin-api:speech-api:assembleRelease` on
2026-10-20 from the sources of host commit `6c08e53e2` (6.8.0), which raises
`SpeechPluginIds.REQUIRED_HOST_VERSION_CODE` from the P1.3 temporary value 5451 to 5456, the first host build with
every speech change of the host (up to `11f75efbe`, VERSION_BUILD 3804 + 1652; roadmap D28, P6.4); only
`SpeechPluginIds.class` differs from the artifact of 2026-10-16. It is the minimum host build the plugin declares.

## sherpa-onnx runtime (lock `../locks/sherpa-onnx.lock`, roadmap D13 / P0.2)

`sherpa-onnx-1.13.8.aar` is the official GitHub Release asset of sherpa-onnx `v1.13.8` (tag commit
`11afbd009a7f8c08f4bcf2fc1b265d0df4670fbf`, published 2026-09-10), 50129134 bytes, SHA-256
`633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96`, Apache-2.0 with the bundled
onnxruntime 1.28.2 (MIT). It carries the Kotlin API (`com.k2fsa.sherpa.onnx`, no consumer rules) and
four native libraries for each of arm64-v8a, armeabi-v7a, x86_64 and x86.

Why a staged file (roadmap appendix D Q2, decided (b) on 2026-10-16): Maven Central has no k2-fsa
coordinate (`https://repo1.maven.org/maven2/com/k2fsa/` answers 404 and a search for
`g:com.k2fsa.sherpa.onnx` finds nothing). JitPack publishes `com.github.k2-fsa.sherpa-onnx:sherpa-onnx:v1.13.8`,
which its build log shows to be a download of this very release asset (same SHA-256), but JitPack
rebuilds artifacts on demand and is not an immutable repository, so the file is staged and pinned here.

Packaging (roadmap D14 / D31): only `libsherpa-onnx-jni.so` and `libonnxruntime.so` enter the APK; the C
and C++ API libraries are excluded because the JNI library does not need them. Every library is 16 KB
aligned; `py .python/verify_native_alignment.py` regenerates `../docs/development/native-abi-report.md`
from the AAR and `--check` keeps it in sync.

To update: download the new release asset, record its tag commit, size and SHA-256 in the lock, update
`THIRD_PARTY_NOTICES.md`, run `py .python/verify_native_alignment.py` and the device tests on every ABI.

## Packaged speech entry (2026-10-20)

The current speech-api.aar is rebuilt from host commit be1b3eee0ab9817fff5ebbdffcada282330e9313 using :plugin-api:speech-api:assembleRelease. SpeechPluginActions adds the separate packaged service action and normal permission; the original signed service, AIDL transaction order, contract version 1 and minimum host build 5456 remain unchanged. This replaces the earlier 0b1d9a0d26dcd68c7f59c403e88c70b4491fd64d7ec38a2edcc14ea9e6a62cb3 artifact.

## Speech contract version 2 (2026-10-26)

The current speech-api.aar (roadmap P8.3.1, D132 - D136) was assembled with :plugin-api:speech-api:assembleRelease from host commit c31ea30eeb4a556c3c56d3c424f7e3933799b118 in a clean clone. ISpeechPlugin appends enrollSpeaker, verifySpeaker, identifySpeaker, listSpeakers, removeSpeaker and the three calls reserved for P8.4 (diarizeFile, detectLanguage, tagAudio) after refreshCatalog, so the 14 transactions of contract version 1 keep their codes; SpeechContract has CONTRACT_VERSION 2 (MIN 1, MAX 2), negotiate(), FEATURES_V1, the kinds speaker / segment / langid / tagger and four features; SpeechCapabilityKeys adds MAX_CONTRACT_VERSION (`speechMaxContractVersion`), SpeechErrorCodes SPEAKER_NOT_FOUND and AUDIO_TOO_SHORT, SpeechLimits the speaker ceilings, SpeechOptionKeys and SpeechResultKeys the speaker keys. The plugin keeps advertising `speechContractVersion` 1 and adds `speechMaxContractVersion` 2 (D136), and SpeechPluginIds.REQUIRED_HOST_VERSION_CODE stays 5456 (D122). Only classes.jar differs from the artifact of host commit be1b3eee0 (18d98c5dd386de30a02c34cd80d44ef822abc5729b6570209ba55119c2990e1f): the ISpeechPlugin classes and the six constant objects above.

## Offline analyses (2026-10-29)

The current speech-api.aar (roadmap P8.4.1, D146 - D151) was assembled with :plugin-api:speech-api:assembleRelease from host commit f3c4443bf1421e5371cb7413c06144e8b1eeefda in a clean clone. The three calls reserved by contract version 2 (diarizeFile, detectLanguage, tagAudio) keep their transaction codes and gain their documentation; SpeechContract adds ANALYSIS_TIMEOUT_MS (10 minutes, renewed by every progress report), SpeechLimits the diarization, language window and tag ceilings, SpeechOptionKeys (`speakers`, `speakerModel`, `identify`, `windows`, `timeline`) and SpeechResultKeys the parallel arrays of the answers. Contract versions, features and REQUIRED_HOST_VERSION_CODE (5456) are unchanged. Only classes.jar differs from the artifact of host commit c31ea30ee (2d45a5e71b1222cebda5b8673cc4d3f5d30dc07258e5ffbbe568db4076e0ccb5): the ISpeechPlugin classes (line numbers only) and SpeechContract, SpeechLimits, SpeechOptionKeys, SpeechResultKeys.

## Speech contract version 3 (2026-11-06)

The current speech-api.aar (roadmap P11.1, D193, D196 - D199) was assembled with :plugin-api:speech-api:assembleRelease from host commit 1b95cc0201d126f92a95aefb83ead34c559b9d88 in a clean clone. ISpeechPlugin appends prepare, release, getResident, setResident, setResidentEnabled, registerResidentObserver and unregisterResidentObserver after tagAudio, so the 22 transactions of contract versions 1 and 2 keep their codes (version 3 takes 23 - 29); ISpeechWakeCallback appends onPaused and onResumed, and the new oneway ISpeechResidentObserver delivers the hits of the resident wake words. SpeechContract has CONTRACT_VERSION 3 (MAX 3), CALL_VERSION_3, the features speechPrepare, speechResident and speechBackgroundWake (FEATURES_V3, counted only from version 3), PREPARE_TIMEOUT_MS and the resident actions; SpeechErrorCodes adds FEATURE_UNAVAILABLE, RESIDENT_UNAVAILABLE and LEASE_NOT_FOUND, SpeechLimits the lease and resident ceilings, SpeechOptionKeys (`keepLoaded`, `background`, the lease and resident keys) and SpeechResultKeys the matching answers. The plugin keeps advertising `speechContractVersion` 1, raises `speechMaxContractVersion` to 3 and declares none of the three features until P11.2 - P11.4 implement them; SpeechPluginIds.REQUIRED_HOST_VERSION_CODE stays 5456. Only classes.jar differs from the artifact of host commit f3c4443bf (e363b32ecb84d9aff9e73b5716a2681bbb740bace324c1ec178310bd76eadd61): the ISpeechPlugin and ISpeechWakeCallback classes, ISpeechResidentObserver and the constant objects above.

## Word timestamps (2026-12-03)

The current speech-api.aar (roadmap P15.3.3, D256 - D264) was assembled with :plugin-api:speech-api:assembleRelease from host commit fdb156299c070f57bdacbf7510701ae33d140daa in an export of that commit. SpeechContract adds the feature speechTimestamps to FEATURES_V3 (counted only from contract version 3), SpeechOptionKeys TIMESTAMPS (`timestamps`, a Boolean of recognize, recognizeFile, listen and thenListen) and SpeechResultKeys WORD_OFFSETS (`wordOffsets`, int[] of UTF-16 offsets into the text), WORD_STARTS and WORD_ENDS (`wordStarts`, `wordEnds`, long[] of milliseconds). Transactions, contract versions and SpeechPluginIds.REQUIRED_HOST_VERSION_CODE (5456) are unchanged; a host without the feature never sends the option. Only classes.jar differs from the artifact of host commit 1b95cc0201 (ad3dff26233d43afac148fce5d2844b3d631694a0517060621bf2dc4d0e1639c): SpeechContract, SpeechOptionKeys and SpeechResultKeys.

## Microphone contention (2026-12-03)

The current speech-api.aar (roadmap P15.4.2 - P15.4.4, D270 - D281) was assembled with :plugin-api:speech-api:assembleRelease from host commit 93333cd86a685041fba47793899abd2001520ba7 in a clone reset to that commit. ISpeechSession appends pause(Bundle) and resume(Bundle) after finishRound, and ISpeechPlugin appends setResidentPaused(Bundle) after unregisterResidentObserver, so every earlier transaction keeps its code (SpeechAidlOrderTest of the host). SpeechContract adds the features speechPause and speechAutoYield to FEATURES_V3 (counted only from contract version 3) and the pause reasons PAUSE_REASON_SCRIPT (`script`) and PAUSE_REASON_APP (`app`); SpeechErrorCodes adds MICROPHONE_BUSY, SpeechOptionKeys AUTO_YIELD (`autoYield`), PAUSED (`paused`) and HOLDER (`holder`, the Binder of the script that holds the resident wake word paused), SpeechResultKeys PAUSED and AUTO_YIELD. Contract versions and SpeechPluginIds.REQUIRED_HOST_VERSION_CODE (5456) are unchanged; a host without the features never calls the new methods or sends the new keys, and the host answers a plugin without them before any transaction. Only classes.jar differs from the artifact of host commit fdb156299c (269cdad8feff1b2231ebf64707106378f50864c905db9f7e9b4ad1255f2b6e12).

## Plugin tool provider (2026-10-22)

plugin-tool-api.aar (roadmap P7.6.1, D99) was assembled with :plugin-api:plugin-tool-api:assembleRelease from host commit 2c55377a9a9d848d5adb149a15104e729f6963ad in a clean clone. The module last changed at 3e811b0ea; host commit 054366be6 bounds results by PluginToolLimits.MAX_RESULT_CHARS (192 Ki UTF-16 units of the JSON and the text together, because the result reaches the host in a oneway Binder callback) and turns a report the host refuses into LIMIT_EXCEEDED instead of a silent drop (roadmap appendix D Q41, MCP roadmap D65). Only classes.jar differs from the previous artifact of host commit b6b1468d4 (c0e31a199d67710a9ea00cb82c5403b4bca1f45b67f6968158c7530309ce2875). The base class PluginToolProviderService exists since b4ae5535e. The AAR keeps org.autojs.plugin.tool.api through its consumer rules and needs the staged common-plugin-api.aar for PluginInfo. It is the same contract the host publishes as io.github.supermonster003:autojs6-plugin-tool-api.

## Plugin settings transfer (2026-11-05)

The current common-plugin-api.aar (roadmap P10.1, host settings roadmap P18.1) is the common-plugin-api 1.1.0 release AAR (unsigned) that host commit 8fe6d154f93ae0b5956ab916a5595aa25b3c4415 stages with :plugin-api:common-plugin-api:mavenCentralBundle (2026-11-05), 63705 bytes. Version 1.1.0 adds settings transfer contract v1 (docs/dev/plugin-settings-transfer-protocol-v1.md of the host): AutoJs6PluginSettingsTransferContract (the meta-data name, the authority suffix, the call methods, error codes and value types), the provider base class PluginSettingsTransferProvider and the SharedPreferences helper SharedPreferencesSettingsTransfer, plus PluginSettingsTransferException. It replaces the artifact of host snapshot 6c151c900e (ed7a71942ffb67255ebad8d8a2c912b01c4a3cdd8aad497baba0687b4072032a); every class of that artifact is still present (11 of 34 classes; their bytecode differs because the module gained constants and was rebuilt with the current toolchain). plugin-tool-api.aar is byte-identical to the plugin-tool-api 1.1.0 release AAR staged by the same host commit, so the same version rule of the host (both libraries publish the same version) needs no new file.

## Shared download kit (2026-11-17)

download-kit.aar (host plugin-center roadmap P13.2, D22, D26, T31) was assembled with :plugin-api:download-kit:assembleRelease in a shallow clone of host 287856198; the module last changed at host commit b38fb2c467a8d7da899eb6d933a774062b8e39b9 (no byte past the expected size is read), 172207 bytes. It is the verified store and resumable fetcher that the host's Plugin Center, app update, code generation models and Ace fonts use: `Range` with `If-Range`, automatic retries, mirrors, one download per file, and the import of a previous downloader's unfinished files (`DownloadStore.importPartial`). core/model/Downloader uses it since 1.6.1 through the plugin's own transport (TransportUrlConnection), so the network policy and the trust configuration stay. The AAR has no consumer rules (no reflection), no Android framework classes and no transitive dependencies in its metadata: it needs kotlinx-coroutines-core (here through kotlinx-coroutines-android 1.11.0) and the platform's org.json (JVM tests use org.json 20231013). Host decision D26: only official plugins stage it, with no Maven coordinate and no compatibility promise, so a change of the host module means a new artifact here and in Ace Editor and 3-Stone AI.
