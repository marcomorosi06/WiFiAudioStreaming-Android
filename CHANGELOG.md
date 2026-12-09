# Changelog

All notable changes to WiFi Audio Streaming (Android). Version numbers are
plain numbers (MAJOR.MINOR.PATCH); the tag is v<version>. Release notes of
the versions before 1.3.0 are on the GitHub releases page and in the app
(What's new); the notes shown by app stores are in
`fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.

## 1.3.0 - 2026-12-07

### The app

- WFAS v3 (draft 8) is the default: devices are paired once (QR, code or
  PIN) and always encrypted (X25519 + ML-KEM-768, ChaCha20-Poly1305).
  Nothing is announced on the network; codes are hidden from screenshots.
  Guests listen and are forgotten when they disconnect.
- One-tap sound presets (Hi-Fi, Balanced, Low latency, All together); PCM or
  Opus, latency and sync to fine-tune.
- Scanning a pairing QR connects and plays by itself; the HTTP stream shows
  a QR for listening in a browser.
- Works on IPv6-only networks, kept to the local link; USB tethering is
  followed by itself.
- New look: violet theme, optional wallpaper colours, calmer motion.
- Links, NFC tags and automation apps can start the server or connect to a
  paired server with WFAS v3; pairing always stays in the app.
- WFAS v2 is kept as legacy, off by default.
- Keys stay on the phone, out of backups. New connection sounds.
- Fixed: sending only the microphone right after installing the app no
  longer closes it.

### Size

- The release APK is shrunk with R8 and resource shrinking, and leaves out
  the data files of BouncyCastle parts it does not use (Picnic, X.509 path
  reviewer): 1.2.x carried about 64 MB of dex. Keep rules in
  `app/proguard-rules.pro`; the release workflow keeps R8's `mapping.txt`.

### Licences

- The licence texts are now in `app/src/main/assets/licenses/`, one file per
  text, with `README.txt` (which text covers which component, with the
  versions) and `files.txt`; Settings > About > Open-source licences lists
  them and opens each one. They replace `res/raw/third_party_licenses.txt`.
- Every text copied from another project is pinned in
  `scripts/licence-copies.lock` (repository, commit, SHA-256 of the text);
  the Gradle task `verifyLicenceCopies` checks the copies on every build, and
  `scripts/check-licence-copies.py --online` checks them upstream. It replaces
  `scripts/check-licence-texts.py` and `scripts/licence-texts.lock`.
- New `licence-inventory.lock` and Gradle task `checkLicenceInventory`, run
  before the release APK is packaged: every library of the APK, with its
  exact version, and every native library for each ABI
  (`lib/<abi>/<name>.so`) must have its texts. It replaces
  `checkThirdPartyNotices` and `scripts/release-dependencies.lock`.
- Added the notices the native libraries need, which the former notices
  missed: libyuv (BSD-3-Clause, with its patent grant) inside CameraX's
  `libimage_processing_util_jni.so`; libzueci (BSD-3-Clause) and Bjoern
  Hoehrmann's UTF-8 decoder (MIT) inside `libzxingcpp_android.so`; LLVM
  libc++ (Apache-2.0 with the LLVM exception), linked into the NDK-built
  libraries. Also added: the LICENSE files of Ktor, zxing-cpp, Tink, Gson,
  kotlinx.serialization and JetBrains annotations; the HACL*, fiat-crypto and
  libopus texts of `libwfas3.so` as separate files; Kotlin's Guava and GWT
  notices.

### Releases

- New release workflow (`.github/workflows/release.yml`, replacing
  `reproducible-apk.yml`): it checks the tag against the version (versionName,
  this file, `Changelog.kt`, the fastlane notes), the WFAS v3 module against
  its manifests, the licence texts online and the pinned files; runs Android
  lint; builds the unsigned APK twice (another folder, time zone, umask, two
  CPU cores) with Gradle's downloads checked strictly; has IzzyOnDroid's
  builder (rbtlog) rebuild it from `.github/izzyondroid/`; and drafts a release
  only if the three APKs are byte-identical (a diffoscope report otherwise),
  with the source archive and a build provenance attestation.
- `verify-release.yml` rebuilds every published release exactly as
  IzzyOnDroid's verification server will.
- `scripts/sign-release.sh` signs the APK on your computer without
  re-aligning it, checks the certificate and checks the result with
  apksigcopier when it is installed (verify-release.yml always does, on
  GitHub Actions); it writes `SHA256SUMS`.
- `scripts/write-gradle-verification.sh` writes
  `scripts/gradle-verification-metadata.xml` (copied into `gradle/` only for
  release builds).
- New `BUILDING.md`, `SECURITY.md` and this file.
