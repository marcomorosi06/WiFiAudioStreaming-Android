# Security

## Reporting a vulnerability

Please report it privately, by email to **marcomorosi.dev@gmail.com**, with a
subject that starts with `[SECURITY ISSUE]`. Say what you found, how to see it
happen, and the version of the app. Please do not open a public issue for it.

WiFi Audio Streaming is made by one person in spare time: you will get an
answer as soon as possible. Once a fix is released, it is named in the
release notes, with your name if you wish.

## Supported versions

Only the latest release gets fixes.

## What the app does, in short

- **WFAS v3** (the default protocol) works only between devices paired once
  with a code, a QR or a PIN, and always encrypts audio, microphone and
  control (`WFAS_PROTOCOL.md`, `Privacy_Policy.md`). Keys stay on the phone,
  out of backups.
- **WFAS v2** (legacy, off by default), **RTP, HTTP, DLNA and Snapcast** are
  open protocols: their clients are not authenticated, and their audio
  travels in the clear. Turn them on only on a network you trust.
- **Internet**: only the update check (to `api.github.com`, can be turned
  off), and links you open. Details: `Privacy_Policy.md`, section 3.

## How the releases are made

- Every input is checked: the WFAS v3 module against its `MANIFEST.sha256`
  files; licence texts against `scripts/licence-copies.lock`; Gradle's
  downloads against `scripts/gradle-verification-metadata.xml`; the Gradle
  wrapper against Gradle's checksums. GitHub Actions are pinned by commit.
- The APK is reproducible: it is built twice, from different folders, time
  zones and umasks, and IzzyOnDroid's own builder rebuilds it from
  `.github/izzyondroid/`; the three must be byte-identical before a draft
  release exists (`BUILDING.md`, "Releasing"). The unsigned APK and the
  source archive carry a build provenance attestation.
- The release key never leaves the developer's computer: the APK is signed
  there, without re-aligning it, and checked against the unsigned one
  (`scripts/sign-release.sh`). Every release is signed with the same key;
  its certificate is in `scripts/release-certificate.sha256`.

## Checking a download

- `sha256sum -c SHA256SUMS --ignore-missing` in the folder of the download.
- `apksigner verify --print-certs wifi-audio-streaming-android-v<version>.apk`:
  the "Signer #1 certificate SHA-256 digest" must be the one in
  `scripts/release-certificate.sha256`.
- The unsigned APK and the source archive of the draft:
  `gh attestation verify FILE --repo marcomorosi06/WiFiAudioStreaming-Android`.
