# Building and releasing

How to build WiFi Audio Streaming for Android, and how releases are made.
The [README](README.md) has the short version.

## What you need

- JDK 17 and the Android SDK (Android Studio installs both; on the command
  line, point `ANDROID_HOME` at the SDK).
- The NDK `27.2.12479018` and CMake `3.22.1`, for `libwfas3`:
  `sdkmanager --install "ndk;27.2.12479018" "cmake;3.22.1"`.
- `git`, and Python 3 for the licence check.

## Build

```bash
git clone https://github.com/marcomorosi06/WiFiAudioStreaming-Android
cd WiFiAudioStreaming-Android
./gradlew assembleDebug        # APK in app/build/outputs/apk/debug/
./gradlew check                # tests, lint, and the licence checks below
```

`./gradlew assembleRelease` makes an unsigned APK in
`app/build/outputs/apk/release/`, to sign with your own key.

Before anything is compiled, the build checks every source file of
`app/src/main/cpp/wfas3` against its `MANIFEST.sha256` files: a missing,
extra or changed file stops it.

## Licences: what the build checks

- **`verifyLicenceCopies`**, on every build: each licence text in
  `app/src/main/assets/licenses/` is the upstream file pinned (repository,
  commit, SHA-256) in `scripts/licence-copies.lock`, is listed in its
  `files.txt` and named in its `README.txt`; the app's own licence is
  `LICENSE.md` and the WFAS v3 texts are the module's own. To check them
  upstream too: `python3 -I scripts/check-licence-copies.py --online`.
- **`checkLicenceInventory`**, before the release APK is packaged: each
  library of the APK, with its exact version, and each native library for
  each ABI (`lib/<abi>/<name>.so`) is in `licence-inventory.lock`, with texts
  that exist, and the lock names nothing the APK no longer has.

The build also stops if the merged manifest asks for a permission the app must
not have (location, storage, contacts and others), as a new library could add
one: `verifyReleasePermissions`, with the list in `app/build.gradle.kts`.

**When a dependency changes**, the release build says what is missing. Then:

1. `./gradlew :app:checkLicenceInventory -PwriteLicenceInventory=true`
   rewrites `licence-inventory.lock` from the APK, guessing the texts of what
   is new (`UNKNOWN` where no rule fits).
2. For a component whose licence is not there yet: add its line to
   `scripts/licence-copies.lock` with `-` as commit and SHA-256, then
   `python3 -I scripts/check-licence-copies.py --fetch NAME --commit COMMIT`
   (the commit of the tag of the version you ship) writes the copy and prints
   the line to put in the lock. List the file in `licenses/files.txt` and name
   it in `licenses/README.txt` (the app lists `files.txt` by itself).
   A native library may contain other code, linked in statically: check its
   build files, not only its name.
3. Replace every `UNKNOWN`, read the diffs, then
   `scripts/write-gradle-verification.sh` (below) and commit everything.

## Releasing

Releases are **reproducible**: [IzzyOnDroid](https://izzyondroid.org/docs/reproducibleBuilds/)'s
builder rebuilds the APK from the tag and compares it with the published one,
byte for byte. The release key never leaves your computer.

### Once, before the first release

Run these on Linux or macOS, from the root of the repository, with the SDK,
NDK and CMake above. Read each result before committing it.

1. **The licence inventory with the native libraries.**
   `./gradlew :app:checkLicenceInventory -PwriteLicenceInventory=true`.
   The committed `licence-inventory.lock` lists the libraries of the APK and
   five native libraries for each of the four ABIs; this run corrects it to
   what the APK really carries. There must be no `UNKNOWN`.
2. **Gradle's dependency verification.**
   `scripts/write-gradle-verification.sh` writes
   `scripts/gradle-verification-metadata.xml`: the SHA-256 of every file
   Gradle downloads for the release build. It lives in `scripts/`, not in
   `gradle/`, on purpose: Android Studio asks for files no release needs
   (sources, javadoc) that a file in `gradle/` would refuse. The release
   build copies it into `gradle/` and runs with
   `--dependency-verification=strict`: every file of the APK is checked, and
   nothing is trusted by name. Run it again after changing a version on
   purpose, and read the diff.
3. **Lint.** `./gradlew :app:lintRelease`. The release workflow runs it and
   refuses a release with lint errors; the report is in
   `app/build/reports/lint-results-release.html`.
4. **The certificate of the release key.** Every version must be signed with
   the key of the versions already published, or Android refuses the update.
   `apksigner verify --print-certs` on the APK of the latest published
   release, and on one you sign now, must give the same
   "Signer #1 certificate SHA-256 digest"; write it, alone on a line, into
   `scripts/release-certificate.sha256`. `scripts/sign-release.sh` then
   refuses any other key.
5. **The signing tool.** apksigner comes with the SDK build-tools. Nothing
   else is needed: IzzyOnDroid's check of the signature (apksigcopier) runs on
   GitHub Actions, in verify-release.yml, once the release is published. If
   apksigcopier is installed, `scripts/sign-release.sh` also runs it before
   you publish.

### Each release

1. **Version.** `versionName` (MAJOR.MINOR.PATCH) and a higher `versionCode`
   in `app/build.gradle.kts`; `## Unreleased` of `CHANGELOG.md` turned into
   `## <version> - <YYYY-MM-DD>`, with the date of the commit you will tag; the first entry of `Changelog.kt` with that version; the
   notes for the stores in
   `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, 500
   characters at most. Run `./gradlew check` before the commit.
2. **Tag.** `git tag v<version> && git push origin v<version>`. The *Release*
   workflow checks the tag, the WFAS v3 module, the licences and the pinned
   files; runs the unit tests, without which nothing is built, and lint;
   builds the unsigned APK twice in IzzyOnDroid's environment (Debian
   bookworm, OpenJDK 17, NDK 27.2.12479018, CMake 3.22.1), the second time from another folder, time zone and umask, on two
   CPU cores; has IzzyOnDroid's own builder
   ([rbtlog](https://codeberg.org/IzzyOnDroid/rbtlog)) rebuild it from
   `.github/izzyondroid/`; and only if the three are byte-identical leaves the
   unsigned APK and the source archive, with a build provenance attestation,
   in a **draft** release. Otherwise there is a diffoscope report and no
   draft.
3. **Sign, on your computer.** Download
   `wifi-audio-streaming-android-v<version>-unsigned.apk` and
   `wifi-audio-streaming-android-v<version>-source.tar.xz` from the draft into
   one folder, then:

   ```bash
   scripts/sign-release.sh --ks ~/keystores/wifiaudiostreaming-release.jks \
     --expect <unsigned-sha256 of the draft> \
     wifi-audio-streaming-android-v<version>-unsigned.apk \
     wifi-audio-streaming-android-v<version>-source.tar.xz
   ```

   It signs with `apksigner sign --alignment-preserved true
   --v1-signing-enabled false` (no re-alignment, so the signed APK is the
   unsigned one plus the signature), checks the certificate, checks with
   `apksigcopier compare` that the signature copied onto the unsigned APK
   gives the signed one (if apksigcopier is installed), and writes
   `SHA256SUMS`.
4. **Publish.** Attach `wifi-audio-streaming-android-v<version>.apk` (the
   recipe looks for that name) and `SHA256SUMS` to the draft, delete the
   unsigned APK and publish it as a release, not a pre-release. Signing any
   other way (Android Studio, or `apksigner` without
   `--alignment-preserved true`) gives an APK IzzyOnDroid cannot reproduce.
   Keep a backup of the key.
5. **Check.** Publishing starts *Verify published release*: rbtlog downloads
   the published APK and repeats IzzyOnDroid's whole check.

**IzzyOnDroid.** To have the app verified there, send them
`.github/izzyondroid/com.cuscus.wifiaudiostreaming.yml`, once: their server
follows new releases by itself.

**What makes the APK reproducible.** Gradle's downloads are pinned and
checked; the SDK platform, build-tools, NDK and CMake are pinned; the native
build maps the folders of the sources and of the build out of the library
(`-ffile-prefix-map` in `app/src/main/cpp/wfas3/CMakeLists.txt`), so the same
tag gives the same bytes in any folder; the APK carries no dependency
metadata (`dependenciesInfo`), and dexing uses a fixed number of buckets
whatever the number of CPUs (`android.dexingNumberOfBuckets` in
`gradle.properties`); PNGs are not crunched. R8 is deterministic too.

**Size.** The release is shrunk by R8 and resource shrinking
(`isMinifyEnabled`, `isShrinkResources`; keep rules in
`app/proguard-rules.pro`), and the data files of BouncyCastle parts the app
does not use are left out. The code is therefore renamed: to read a stack
trace from a release, use the `mapping-v<version>` artifact of its *Release*
run, or rebuild the tag (the same tag gives the same `mapping.txt`), with
`retrace` from the SDK's cmdline-tools. When R8 stops on "Missing classes",
it writes the rules it needs in
`app/build/outputs/mapping/release/missing_rules.txt`: check that the code
that needs them is not used, then add them to `proguard-rules.pro` with a
comment.
