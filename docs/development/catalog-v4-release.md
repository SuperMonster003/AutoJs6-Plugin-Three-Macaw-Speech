# Catalog v4 release gate (D108, D235, D236, P15.7.1)

Verified on 2026-12-03. This closes the Shared-Assets catalog signature gate for plugin 1.7.0 (roadmap P14.6, folded
into P15.7.1); the plugin APK, device and release gates keep their own evidence in roadmap P15.7.2 and P15.7.3.

## Published assets

- Shared-Assets commit: `b7b7891cdfed0f4222864211db2ddd9cc52829d0` (maintainer signature and promotion), on top of the
  prepared commit `2329569` (release 4 candidate in `catalogs/pending/v4`) and `45e7be9` (the repository LICENSE).
- Immutable release: [speech-models-v4](https://github.com/SuperMonster003/AutoJs6-Shared-Assets/releases/tag/speech-models-v4),
  tag at the same commit.
- Successful publication and full download verification: [workflow 47120058725](https://github.com/SuperMonster003/AutoJs6-Shared-Assets/actions/runs/47120058725).
- Published at 2026-12-03 21:51:30 Asia/Taipei (13:51:30 UTC).
- 1 new model archive, `autojs6-speech-tts.matcha.icefall.zh-en-v1-0462b7e9.tar`, 149,522,944 bytes (142.6 MiB), plus
  two catalogs and their signatures: 5 assets.
- Release 4 is published in the same two wire schemas as release 3 (D127), at `catalogVersion` 4 and built on the
  signed release 3 pair kept in `catalogs/history/v3/`: `catalog-v3.json` with 31 models (the 30 of release 3 and
  `tts.matcha.icefall.zh-en`) for 1.3.0 and later, and `catalog-v2.json` with the 26 models of the existing kinds for
  1.2.0 and earlier.
- `tts.matcha.icefall.zh-en` is the recommended text-to-speech model, so it is the default Chinese voice of 1.7.0
  (D235, D236); AISHELL-3 and MeloTTS are no longer recommended.
- The 31 models have 33 versions. 3 versions stay upstream-only with an empty mirror, as in release 3:
  `asr.zipformer-streaming.ko.2024-06-16.int8`, `asr.zipformer-streaming.zh.2025-06-30.int8` and
  `tts.vits.piper.ar-jo-sa-miro-v2-high.int8`. Release 4 adds no mirror for them (finale F-Q28, roadmap appendix D D294).

## Signature and bundled bytes

Both catalogs were signed offline by the maintainer with the existing speech-models ECDSA P-256 family key,
`p256-bf5f0f579c7fbef1`. No key rotation or private-key copy was required.

| File | Bytes | SHA-256 |
| --- | ---: | --- |
| `catalog-v3.json` | 1,437,409 | `4364d8a8a567d293c72050eb8348b4320291dcf30009a6a3803fae39e17632ba` |
| `catalog-v3.sig.json` | 222 | `4cdba8a85bb61ef7fd7e83d4df06747cf59d131d54c67028ace9c21f4582c5d6` |
| `catalog-v2.json` | 1,423,818 | `2be810cf6e9b8658178ba308dcd2ab1db8b65647efc06e1370cf9d01f14d8dbf` |
| `catalog-v2.sig.json` | 222 | `7e00b033e791da185e53424dfbb3a4f5201055b6eba7a514efea710fc45330dd` |

All 5 release assets were downloaded into an empty directory and checked with
`verify_release.py --downloaded-release --companion catalog-v2.json catalog-v2.sig.json` (the archive by name, size,
SHA-256 and canonical USTAR content) and `verify_catalog.py` with the pinned public key for both catalogs, against
`catalogs/history/v3/` as the previous release. The downloaded catalogs and signatures equal, byte for byte, the files
on Shared-Assets `main` and the reviewed `pending/v4` candidates. The plugin bundles `catalog-v3.json` and its
signature from that download in place of the release 3 pair.

`CatalogRules.BUNDLED_SCHEMA` stays 3 and `ThreeMacawSpeechContract.CATALOG_VERSION` is now 4.
`locks/speech-catalog.lock` records both digests and the immutable release provenance, and `BundledCatalogTest` checks
the bytes, the version, the release tag, the default Chinese voice, the signature and the key ID. A 1.6.x install that
cached release 3 keeps working: the bundled release 4 is newer, so the plugin reads it first (`ModelCatalogRepository`
picks the later `catalogVersion`), and a refresh downloads the same release 4.

## Validation scope

- Shared-Assets: speech-model-distribution tests 70 / 70 at `b7b7891`; release workflow: all steps passed, including
  the distribution tests, the signed input and history checks, catalog and archive reproduction, immutable publication
  and full read-back.
- Plugin: the catalog test classes pass with the new snapshot (roadmap P15.7.1); the full JVM run, the release build
  and the device checks of the final package (signature check of a refreshed catalog and a mirror download of the
  Matcha voice) are recorded in roadmap P15.7.2 and P15.7.3.
