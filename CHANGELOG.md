# Changelog

All notable changes to WiFi Audio Streaming (Android). Version numbers are
plain numbers (MAJOR.MINOR.PATCH); the tag is v<version>. Release notes of
the versions before 2.0.0 are on the GitHub releases page and in the app
(What's new); the notes shown by app stores are in
`fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.

## 2.0.1 - 2026-12-27

- WFAS v3, sending from the phone: the audio could stutter all the time, on
  some phones always and on others only now and then, when the phone was a
  few milliseconds slower (issue #14, reported by Sebluu). Between one block
  and the next the app took the capture for silent and sent silence, many
  times a second, for a time whose audio was about to arrive.
  - Silence is now put in only where no captured block can begin any more,
    and the first block after it starts exactly where it ends: a packet never
    holds audio of two moments. With unit tests.
  - The capture is read soon after it has audio, instead of after a sleep as
    long as its whole buffer, and its buffer is twice as long: a read that
    comes a little late no longer loses audio.
  - WFAS v2 and the protocols are unchanged.
- HTTP: with two or more browsers on the stream each one heard only a part of
  the audio, because they took turns on one queue. Now each has its own and
  hears all of it, with a unit test, and a browser that connects no longer
  starts from up to 2 seconds of old audio.
- RTP and DLNA: the queues hold more blocks, now that the capture hands over
  shorter ones: a short stall of the network does not cost audio.
- WFAS v3: a network whose address has no broadcast address set is searched
  too. Before, the search for devices went nowhere there.

## 2.0.0 - 2026-12-26

2.0.0 because WFAS v3, the new default, does not talk to 1.x: a phone with
2.0 and a computer with 1.x (or the other way round) connect only after one
of them turns WFAS v2 back on. Update both apps to 2.0. The desktop app's
command line changed too in 2.0 (its own CHANGELOG lists how); nothing of
that applies here: this app has no command line.

### The app

- RTP, HTTP, DLNA and Snapcast no longer force multicast with WFAS v3: the
  server delivers to each device or to the group as chosen, and feeds them
  from its own capture either way (RTP goes to its own group). Before, the
  browser stream alone put every listener on multicast, which many routers
  do not carry between the wired side and Wi-Fi. WFAS v2 still needs
  multicast for them, and its switch says so. Decided in one place
  (ServerDelivery), with a unit test.
- USB mode means the cable only, for every protocol. WFAS v3 already kept
  to the cable; now WFAS v2 ("Off with USB mode on") stays off the network
  for as long as USB mode is on, not only while the cable is up, so a cable
  that drops no longer hands the stream to Wi-Fi, and its group stream
  waits for the cable instead of leaving through Wi-Fi. HTTP is served on
  the cable address only, to callers on the cable; RTP goes to a client or
  a group on the cable only; DLNA and Snapcast, which need a network, stay
  off. Nothing is sent while the cable is not there. "Always on" keeps
  WFAS v2 on both, as chosen. The group stream of WFAS v2 no longer leaves
  through a network where WFAS is off.
- A security notice after the welcome screen and the changelog, on a first
  install and on an update: the WFAS v3 encryption is experimental, made by
  a student, and must be treated as not secure; prefer the USB cable or a
  network you trust; no warranty, as in the EUPL. The app starts only once
  it is accepted (closing it otherwise), and WFAS v3 does not run before
  that, from tiles, widgets or automations either. Settings > About shows
  it again. Its acceptance is not backed up.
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
- New look: a violet theme taken from the icon's lavender, optional
  wallpaper colours, calmer motion. With the wallpaper colours off, the
  animated splash screen uses the app's colours too (Android 13 and later,
  from the launch after the change; Android 12 cannot change the splash, so
  there it keeps the wallpaper colours).
- Logs: nothing goes to logcat unless Settings > About > Developer > "Write
  logs to logcat" is on (off by default, in every build). All log lines are
  in English.
- Appearance and feedback hero: the motion mark no longer bounces by
  itself; it changes shape when calm motion is switched.
- Pairing both ways (WFAS v3): every new pairing lets each side listen to
  the other; before, a pairing made to listen let only this phone listen,
  and the other side was refused. A server's menu has "Can listen to this
  phone", which takes that back or gives it again at once, without pairing
  again (also for pairings made before). The permission is kept only on
  this phone: nothing changes on the network and the engine is untouched.
- Black and white (Settings > Appearance and feedback): greys only, on
  pure black (#000000) in the dark theme and white in the light one, for
  the app, the widgets and, from Android 13, the splash; errors stay red.
- Settings in pages (Audio, Connection, Server protocols, Appearance and
  feedback, Shortcuts and automation, Older devices (WFAS v2) while v3 is
  on, About), each with what it is set to on the list. Every page opens
  with a live picture of its settings, in Material 3 Expressive shapes that
  change as the settings are switched; About shows the app, its version and
  licence, and groups its links as buttons. A search over every setting
  opens the right page and shows the group. On a tablet or an unfolded
  phone the list and the page sit side by side. The titles use a subset of
  Google Sans Flex.
- The waves of the connected clients card follow the outline of the flower
  they leave, instead of being circles around it.
- Links, NFC tags and automation apps can start the server or connect to a
  paired server with WFAS v3; pairing always stays in the app.
- WFAS v3 outside the app: a Last server tile, a tile for each paired
  server (up to four, with its name and its badge), the Paired servers
  widget and a launcher shortcut for each server, all playing it with one
  tap and stopping it with another. A server's menu in the app adds its
  tile (Android 13 and later) or pins its shortcut. They read a snapshot of
  the pairings (slot and name, no keys) that is never backed up, and every
  request is checked again against the pairings before anything connects.
- The WFAS v3 widget and tiles say "Listening to" only while connected and
  "Connecting to" while searching or waiting (a tap still stops it), also
  with the app closed. The engine itself tells them the session, and a
  session left by a process that is gone is not shown.
- The client tile and widget of WFAS v2 are now called "Client Manager
  (WFAS v2)"; without a fixed address the tile only opens the app (it used
  to play the last v3 server: the Last server tile does that now). The
  server widget shows "WFAS v3" and the number of pairings instead of the
  address while v3 is on. The widgets follow the app's colours when the
  wallpaper colours are off.
- WFAS v2 is kept as legacy, off by default.
- Keys stay on the phone, out of backups. New connection sounds.
- Privacy: the list of the devices that connected to the Snapcast server of
  the phone (names, MAC and IP addresses) and its random Snapcast identifiers
  no longer go into cloud backups and device transfers.
- Fixed: sending only the microphone right after installing the app no
  longer closes it.
- Fixed: things the app opened and never gave back, so that a phone that ran
  it for days used a little more each time. Every WFAS v2 session, sent or
  received, and every check of a server's mode left a network selector open;
  every search for devices left one more background check running, once every
  2 seconds. A socket or an audio codec whose setup fails is closed too, also
  while the app tries again after a drop. The protocols are unchanged.

### Network, sound and other devices

- The stream resumes by itself after the network drops, for instance when a
  phone hotspot loses the computer (desktop issue #21), the same in both apps:
  - WFAS v2: the receiving side waits up to 10 minutes instead of
    disconnecting after 3 seconds, and goes on with the same session, without
    asking anything. Before, the server also stayed busy with the lost
    device and refused it when it came back. A sending device that loses
    its own network waits in the same way. After a loss, a session without
    a key resumes only on the same network, and the microphone is held until
    then. With several auto-connect addresses the wait is 30 seconds.
  - WFAS v2 multicast: the groups are joined again after a drop.
  - Discovery and auto-connect hear a network that comes up after they
    started. Before, a list opened while the Wi-Fi was down stayed empty.
  - WFAS v3 does the same, and also finds a server that comes back with another
    address when it was reached by its address, as auto-connect does.
  - The messages and the versions of the protocols are unchanged.
- Fewer short cuts while listening with the screen off (issue #13). The
  WFAS v2 client took no lock at all, and the RTP and Snapcast ones kept
  the CPU awake but not the Wi-Fi radio: now all three hold a wake lock and
  the Wi-Fi locks, as the WFAS v3 client already did, and the server takes
  the high performance Wi-Fi lock too. They are released when the session
  ends, after 8 hours for RTP and Snapcast, and while a WFAS v2 group has
  been silent for 5 minutes. From Android 14 the system honours the Wi-Fi
  locks only with the screen on. No new permission; the protocols are
  unchanged.
- The receiving side of WFAS v3 hides what the network loses:
  - A lost PCM packet is hidden, by repeating the last period of the sound,
    instead of making the audio jump ahead with a click. Gaps up to 60 ms are
    filled; longer ones fade out. A packet that comes late never plays out of
    order.
  - The small corrections of the playout speed do not drop or repeat single
    samples, which would be a faint crackle, and the playout starts on time,
    so most of them are not needed.
  - Concealed audio does not count as network jitter, so a loss does not raise
    the latency.
  - Audio captured at a rate other than that of the stream (Opus always runs
    at 48 kHz) keeps its treble, with a proper resampler.
- IPv6-only networks (desktop issue #19), the same in both apps:
  - The address a device gives itself for 464XLAT (CLAT, 192.0.0.0/29) no
    longer counts as an IPv4 network: the phone could show,
    and put in a QR code, an address nobody can reach. On a Wi-Fi without
    IPv4 it now shows its IPv6 address, not the one of mobile data.
  - RTP goes to the IPv6 group [ff02::5746] when there is no IPv4, as the
    WFAS v2 audio already did, and the SDP describes IPv6 addresses.
  - The QR code of a multicast server names the group really used.
  - "IP version" in the network settings: automatic, IPv4 only or IPv6
    only, for WFAS v2, discovery and RTP.
  - The list of network interfaces also shows those with IPv6 only.
  - WFAS_PROTOCOL.md describes the IPv6 group, in use since 1.2. The
    packets and the protocol version are unchanged.
- DLNA (desktop issue #18), the same in both apps:
  - "Automatic" now prefers WAV to raw LPCM: the same samples, but some
    receivers list LPCM and do not play it. A format that a receiver refuses,
    or that stops before it ever played, gives way to the next one. A format
    chosen by hand is still the only one tried.
  - While nothing plays, the receiver gets silence instead of no data, so it
    switches its input at once and keeps the stream in a pause. The silence
    replaces the missing audio, so pauses do not add delay.
  - With several networks or a VPN, the receiver is given the address on the
    network it shares with this device.

### Size

- The release APK is shrunk with R8 and resource shrinking, and leaves out
  the data files of BouncyCastle parts it does not use (Picnic, X.509 path
  reviewer): 1.2.x carried about 64 MB of dex. Keep rules in
  `app/proguard-rules.pro`; the release workflow keeps R8's `mapping.txt`.

### Licences

- The title font of the settings, `res/font/title_flex.ttf`, is a subset of
  Google Sans Flex 5.000 (SIL OFL 1.1), renamed "WFAS Title": its licence
  and Google's trademark notes are in `assets/licenses/google-sans-flex/`,
  pinned in `scripts/licence-copies.lock`. `scripts/make-title-font.py`
  makes the same file, byte for byte, from the pinned font of google/fonts.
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
- Before anything is built, the unit tests must pass, and a tag is refused
  when this file still has an "Unreleased" section or an old date, or when
  the store notes are longer than the 500 characters the stores show.
- Every build fails if the merged manifest asks for a permission the app must
  not have (location, storage, contacts, phone and others), which a library
  could add without a word.
- `verify-release.yml` rebuilds every published release exactly as
  IzzyOnDroid's verification server will.
- `scripts/sign-release.sh` signs the APK on your computer without
  re-aligning it, checks the certificate and checks the result with
  apksigcopier when it is installed (verify-release.yml always does, on
  GitHub Actions); it writes `SHA256SUMS`.
- `scripts/write-gradle-verification.sh` writes
  `scripts/gradle-verification-metadata.xml` (copied into `gradle/` only for
  release builds).
- New `BUILDING.md`, `SECURITY.md` and this file. The README is rewritten: what
  the app does, how to start, and links. The details moved to two new pages,
  `USER_GUIDE.md` and `AUTOMATION.md`, and the whole security notice to
  `SECURITY.md`.
- New store images (fastlane, also in the README) with the 2.0.0 interface,
  after the Material 3 Expressive guidelines and the Google Play ones for
  screenshots: 9:16, no device frames, short headlines, in the colours of
  the app. Sending, listening, pairing, connected clients and sound presets,
  the other protocols, the home screen widget and the themes. Screens drawn
  from the sources of the app, some of them put together from its parts;
  device names and addresses are examples.
- The store description covers WFAS v3 and says that its encryption is
  experimental.
