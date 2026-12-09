# Third-Party Software & Licenses — WiFi Audio Streaming (Android)

Copyright (c) 2025-2026 Marco Morosi and contributors. The app is licensed
under the **EUPL v1.2** (see `LICENSE.md`), except for the two sound files
described below.

This page summarises the licences of what the APK contains. The complete,
authoritative list, with the versions, is
**[`app/src/main/assets/licenses/README.txt`](app/src/main/assets/licenses/README.txt)**;
the full text of every licence and every NOTICE file they require is next to
it in [`app/src/main/assets/licenses/`](app/src/main/assets/licenses), one file
per text, and the app shows each of them in Settings > About > *Open-source licences*.

## Not under the EUPL

| File | Origin | Terms |
|---|---|---|
| `app/src/main/res/raw/connection_sound.wav`, `app/src/main/res/raw/disconnection_sound.wav` | Free sounds | No restriction: they can be used, changed and redistributed, also commercially, with no attribution required. |
| `app/src/main/res/font/title_flex.ttf` (the settings' titles) | A subset of [Google Sans Flex](https://github.com/googlefonts/googlesans-flex) 5.000, made by [`scripts/make-title-font.py`](scripts/make-title-font.py) from the font of google/fonts at a pinned commit and renamed "WFAS Title" | SIL Open Font License 1.1, no Reserved Font Name: `licenses/google-sans-flex/OFL.txt`. "Google", "Google Sans" and "Google Sans Flex" are trademarks of Google LLC (`licenses/google-sans-flex/TRADEMARKS.md`); the app is not affiliated with Google. |

## Credits for the app's own content

- **WFAS v2 protocol**: the C reference implementation is published separately
  under the MIT License ([`wfas-protocol`](https://github.com/marcomorosi06/wfas-protocol),
  © 2026 Marco Morosi). It is not bundled in this app.
- **WFAS v3 protocol**: the specification and the C reference core are in
  [`app/src/main/cpp/wfas3/core`](app/src/main/cpp/wfas3/core), under the MIT
  License (© 2026 Marco Morosi), and are compiled into the app (`libwfas3.so`).

## What the APK contains

| Component | Licence |
|---|---|
| AndroidX and Jetpack Compose (activity, appcompat, camera 1.4.2, compose, core, datastore, glance, lifecycle, room, security-crypto, sqlite, work and the others listed in the notices), with their native libraries | Apache-2.0 |
| Kotlin standard library and kotlin-reflect, kotlinx.coroutines 1.8.1, kotlinx.serialization | Apache-2.0 (Kotlin's stdlib also contains Boost-licensed code) |
| Ktor 2.3.11 (network, io, utils) | Apache-2.0 |
| ZXing Core 3.5.3, zxing-cpp 2.3.0 | Apache-2.0 |
| `libzxingcpp_android.so` (zxing-cpp 2.3.0): zxing-cpp, libzueci 1.0.1 with Bjoern Hoehrmann's UTF-8 decoder, LLVM libc++ | Apache-2.0; BSD-3-Clause (libzueci); MIT (the decoder); Apache-2.0 with the LLVM exception (libc++) |
| `libimage_processing_util_jni.so` (CameraX camera-core 1.4.2): CameraX, libyuv | Apache-2.0; BSD-3-Clause with Google's patent grant (libyuv) |
| `libsurface_util_jni.so` (camera-core), `libandroidx.graphics.path.so` (graphics-path 1.0.1) | Apache-2.0 |
| Tink (used by AndroidX security-crypto), Gson 2.8.9, Guava ListenableFuture, AutoValue annotations, JSpecify, JetBrains annotations | Apache-2.0 |
| `libwfas3.so` (WFAS v3): the WFAS v3 reference core, HACL* (hacl-packages) with the KaRaMeL headers, libcrux ML-KEM-768, fiat-crypto (Curve25519 field arithmetic), libopus 1.5.2; source in [`app/src/main/cpp/wfas3`](app/src/main/cpp/wfas3), each file pinned by SHA-256 | MIT (WFAS v3 core, HACL*, libcrux, fiat-crypto used under MIT), Apache-2.0 (KaRaMeL headers), BSD-3-Clause (libopus, with royalty-free patent licences) |
| Bouncy Castle 1.86 (`bcprov-jdk18on`) | Bouncy Castle Licence (MIT) |
| SLF4J API 1.7 | MIT |

AAC encoding uses Android's own `MediaCodec` API: unlike the desktop app, the
APK bundles no FFmpeg and no other third-party media codec. It contains no
proprietary dependency and no Google Play Services or ML Kit component.

No component of the APK is under the GPL or the LGPL, so none asks for its
source code to be offered next to the APK; the APK as a whole is distributed
under the EUPL v1.2, and each component stays under its own licence. The
source of the app itself, `libwfas3` included, is this repository at the tag
of the release.

## How the build keeps this true

- **The licence texts are the upstream ones.** Every text copied from
  another project is pinned, by repository, commit and SHA-256, in
  [`scripts/licence-copies.lock`](scripts/licence-copies.lock). The Gradle
  task `verifyLicenceCopies` checks every copy on every build, and that every
  file of the folder is listed in its `files.txt` (what the app reads) and
  named in its `README.txt`; the app's own licence must be `LICENSE.md` and
  the WFAS v3 texts the module's own `LICENSE` and `NOTICE`.
  [`scripts/check-licence-copies.py`](scripts/check-licence-copies.py) does the
  same, and with `--online` reads each text upstream at the pinned commit.
- **Every library and native library has its texts.** `checkLicenceInventory`
  runs before the release APK is packaged: every module of the APK, with its
  exact version, and every `lib/<abi>/<name>.so` of it must be in
  [`licence-inventory.lock`](licence-inventory.lock) with texts that exist,
  and the lock may name nothing the APK no longer carries. So a new or
  updated dependency cannot ship before its licence is in the app: run
  `./gradlew :app:checkLicenceInventory -PwriteLicenceInventory=true`, read the
  result, add the texts of what is new, and commit.
- **Both run before every release.** The release workflow runs the online
  check first, and builds the APK only if it passes (see
  [`BUILDING.md`](BUILDING.md)).
