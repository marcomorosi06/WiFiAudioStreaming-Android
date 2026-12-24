<div align="center">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/blob/master/fastlane/metadata/android/en-US/images/icon.png?raw=true" alt="WiFi Audio Streaming Icon" width="120" />
  <h1>WiFi Audio Streaming (Android)</h1>

  <a href="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/releases">  
    <img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" alt="Get it on GitHub" height="80">  
  </a>
  <a href="https://apt.izzysoft.de/packages/com.cuscus.wifiaudiostreaming">  
    <img src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroid.png" alt="Get it on IzzyOnDroidGitLab" height="80">  
  </a>  
</div>

Turn your Android device into a **versatile wireless audio transmitter, receiver, or web server**.  
This application allows you to send your phone's audio to any device on the local network (PC, browser, media player), or listen to audio from another device, all without root.  

🌐 **Website**: [marcomorosi.eu/wifi-audio-streaming](https://www.marcomorosi.eu/wifi-audio-streaming/)

> [!NOTE]
> **WFAS v3 is still in development.** The current releases still ship **WFAS v2** as the native protocol. Everything this README says about WFAS v3 describes the development code in this repository, and it will reach a release once v3 is ready.

---

## 📸 Overview  

<p align="center">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png?raw=true" width="700">
</p>
<p align="center">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png?raw=true" width="180">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/3.png?raw=true" width="180">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/4.png?raw=true" width="180">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/5.png?raw=true" width="180">
</p>
<p align="center">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/6.png?raw=true" width="180">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/7.png?raw=true" width="180">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/8.png?raw=true" width="180">
</p>

---

## ✨ Key Features  

* **WFAS v3, pairing and privacy first (default)**: Devices pair once, with a QR code, a code or a PIN (with a 6-digit code to compare), and from then on only paired devices can connect. Every session is encrypted with ChaCha20-Poly1305, with keys from a hybrid X25519 + ML-KEM-768 (post-quantum) handshake, renewed during the session. Servers do not announce themselves, the v3 port opens only while it is used, and codes are hidden from screenshots. Full server controls: uncompressed PCM or Opus at a chosen bitrate, latency, synchronised playback across clients, multicast, guests that are forgotten when they leave. The keys stay on the phone, protected by the Android Keystore and excluded from backups. The specification still marks WFAS v3 experimental until an independent review. *(In development: the current releases still use WFAS v2.)*
* **Multi-Protocol Architecture**: Stream using the native low-latency protocol (**WFAS v3**, or **WFAS v2** as legacy), standard **RTP** for external media players, **HTTP** to listen directly from any web browser (Chrome, Safari, Smart TVs), **DLNA/UPnP** to push audio to AV receivers and smart TVs with no app on the receiving end, or **Snapcast** to drive a synchronised multiroom setup.
* **WFAS v2 (legacy) Password Protection & Encryption**: WFAS v2 is off by default and can be turned back on in the settings for devices that do not have v3 yet (only one of the two is on at a time); the app explains the difference first, marks v2 servers with a small badge and tells you before connecting to one. With v2 you choose who can connect with **Off**, **Ask**, or **Key** authorization modes. In Key mode, the client proves it knows the shared password through a mutual HMAC-SHA256 challenge-response (the password itself never touches the wire), and the same key derives per-session **ChaCha20-Poly1305** encryption — on by default — so every audio packet is sealed and authenticated end-to-end, on both unicast and multicast, no PKI required. See [`WFAS_PROTOCOL.md`](WFAS_PROTOCOL.md). The key, QR pairing and encryption protect **WFAS only**: RTP, HTTP, DLNA and Snapcast carry the same audio without either, so with a key set and one of them enabled the app asks before starting the server.
* **Smart Auto-Connect**: The app can automatically connect to prioritized IP addresses as soon as they are detected on the network, even in the background.
* **Automation & Scripting**: Trigger the app from the outside via home-screen shortcuts, deep links (`wifiaudio://`), or broadcast intents (Tasker, MacroDroid, NFC tags). Save full server/client configurations as named, one-tap presets. External commands are refused until you enable them in *Automation & Scripting*, and once enabled every command coming from outside the app must carry a per-install secret token, shown on that same screen — the URIs and commands generated there already include it, so no other app on the device can drive the streaming. The token is sealed with an Android Keystore key that never leaves the device, and is excluded from cloud backup and device-to-device transfer, so it stays bound to the phone that generated it. See [Automation commands](#automation-commands) below.
* **Widgets & Quick Settings**: With WFAS v3, a Last server tile, a tile for each paired server (up to four), the Paired servers widget and a launcher shortcut for each server play it with one tap. The WFAS v2 client tile and widget (marked "WFAS v2") stay for servers that do not have v3 yet; the server tile and widget start the server with the protocol in use.
* **Internal Audio Streaming**: Stream your device's internal audio (apps, games, music) to other devices (requires Android 10+).  
* **Automatic & Smart Manual Discovery**: With WFAS v3 a client finds the servers it is paired with by itself, with probes only those servers recognise. WFAS v2 servers are found via a UDP multicast beacon (group `239.255.0.1`, port `9091`), and the device list badges each server as Multicast/Unicast and whether it is encrypted or requires a key. If entering an IP manually, the app automatically detects if the host is using Unicast or Multicast.
* **Network Interface Selection**: Manually select your active network interface to bypass VPN routing issues or handle multiple Wi-Fi/LAN connections.
* **Server Volume Control**: Adjust the transmission volume directly from the UI or by using your device's physical volume buttons while streaming.
* **Dark Screen Mode**: When your phone is acting as a client, locking the screen or leaving the app lets Android throttle the background process to save battery, which can introduce audio artifacts. Dark Screen mode keeps the app active with the screen technically on, showing either a pure-black overlay or an outlined theme, ideal for OLED displays that want to look "off" without actually going to sleep.
* **Automatic Update Checker**: Checks GitHub for new releases on startup (on by default; you can turn it off during onboarding or in Settings), or on demand, with release notes shown right inside the app. The check is a single request to `api.github.com` for the latest release tag; see [`Privacy_Policy.md`](Privacy_Policy.md).
* **Modern Interface**: Rebuilt from the ground up with **Jetpack Compose** and a full **Material 3 Expressive** redesign, featuring dynamic colors and bilingual support (EN/IT).

---

## ⚠️ Security & Encryption Notice

**The WFAS v3 encryption is experimental and must be treated as NOT SECURE.** WFAS v3 encrypts the pairing and the audio, but the protocol and its code are new and have not been reviewed by any independent expert, and they were written by a student, not a cryptographer. Assume that someone on the same network could listen to your audio or tamper with it; the same goes for the optional encryption of WFAS v2. Always prefer the USB cable, or a home or office network you trust, and do not use the app on public or shared networks. The app shows this notice after the welcome screen and the changelog, on a first install and on an update, and starts (WFAS v3 included) only once it is accepted; it can be read again in Settings, About.

The software is provided under the EUPL 1.2, **"AS IS"** and without any warranty; to the extent permitted by law, the author is not liable for any damage or problem arising from its use.

The optional WFAS encryption feature is intended at most as a lightweight privacy and traffic-protection layer for trusted local networks (LAN/P2P).

It is **not intended to provide protection against high-threat attackers, hostile networks, or security-critical environments**, and it should not be relied upon as a substitute for a dedicated secure transport or other security mechanisms where stronger guarantees are required.

Users and integrators are responsible for evaluating whether WFAS's security properties and their network environment are appropriate for their intended use.

The WFAS protocol and its reference implementations are provided under the terms of their respective open-source licenses. No additional security guarantees are implied beyond those explicitly documented by the protocol and implementation.

Security issues should be reported to the project maintainers so they can be investigated and addressed in future releases.

What the app sends, stores and to whom is described in [`Privacy_Policy.md`](Privacy_Policy.md).

---

## 📡 Protocol Guide

Choose the best streaming protocol for your needs:

* **WFAS v3 (Native, default)**: The same low latency, with pairing by QR code, code or PIN and encryption that is always on. Both devices need this app (or the desktop app) with WFAS v3. Its specification and C reference core ship with the app's source, in `app/src/main/cpp/wfas3/core`. *(In development: the current releases still use WFAS v2.)*
* **WFAS v2 (Native, legacy)**: Best for minimal latency and strict synchronization. Requires the app installed on both the sender and receiver. Ideal for gaming and watching videos. Optional password protection and end-to-end encryption. The wire protocol is openly documented and versioned, with a dependency-free C99 reference implementation for embedded and firmware projects: 👉 [wfas-protocol on GitHub](https://github.com/marcomorosi06/wfas-protocol).
* **RTP**: The industry standard for external media players. Generates an `.sdp` file that can be opened with VLC, Kodi, or FFplay.
* **HTTP (Web)**: Maximum compatibility using high-efficiency hardware AAC encoding. Listen from any device with a browser. *(Note: Browsers enforce internal buffering, introducing a standard 1–3 second delay).*
* **Snapcast**: Turn the phone into a Snapcast server so every snapclient on the network plays the same audio in lockstep. The stream protocol lives on TCP 1704 and the JSON-RPC control API on 1705, both advertised over mDNS, so Raspberry Pi and ESP32 clients, Home Assistant and the official Snapcast apps discover and manage it without any extra configuration. PCM, FLAC and Opus are all available; the sync itself is driven by chunk timestamps generated from a sample counter, so playback stays aligned across rooms.
* **DLNA / UPnP**: Push the stream straight to AV receivers, soundbars and smart TVs, with no app on the other side. The app discovers renderers over SSDP, negotiates the audio format with each one through `ConnectionManager::GetProtocolInfo` (LPCM, WAV or AAC), then drives them over `AVTransport`. Selected renderers are remembered and reconnected automatically, and a watchdog re-issues playback if a device drops the stream. *(Note: DLNA receivers buffer heavily — expect several seconds of delay, so this is meant for music, not for video or gaming).*

Devices on the local network running an incompatible protocol version are now detected immediately during the handshake, both sides get a clear error instead of silently timing out.

---

## 💻 Desktop Version  

The project is also available for **Windows and Linux**!  
Turn your computer into a wireless audio transmitter, receiver, or web server.  

[![Available on GitHub](https://img.shields.io/badge/Available%20on-GitHub-181717?style=for-the-badge&logo=github)](https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/)  
[![Available on GitLab](https://img.shields.io/badge/Available%20on-GitLab-FC6D26?style=for-the-badge&logo=gitlab)](https://gitlab.com/marcomorosi.dev/WiFiAudioStreaming-Desktop/)  

---

## 🚀 Quick Start  

### Required Permissions  
* **Screen Capture (for Internal Audio)**: To stream internal audio, Android requires starting a temporary "screen capture" session. Only audio is recorded, no images.  
* **Notifications**: A persistent notification keeps the streaming service active and stable in the background.  
* **Audio (Optional)**: `RECORD_AUDIO` is only requested if you manually enable the microphone streaming feature in the settings.

---

### Sending Audio (Server Mode)  
1. Launch the app and select **Send (Server)**.  
2. In **Audio Source**, enable **Internal Audio**.  
3. Choose your preferred protocol in the settings (WFAS, RTP, or HTTP Web).  
4. For WFAS/RTP, choose **Multicast** (multiple clients) or **Unicast** (single client). In Unicast the server serves one client at a time: while a session is running it disappears from other devices' lists, and any other device that tries to connect is told the server is busy instead of being left waiting.  
5. With WFAS v3 (the default) tap **QR or code** or **PIN** in the WFAS v3 panel to pair a new device; on the client, **Pair a server**. With WFAS v2 (legacy) set an authorization mode (**Off**, **Ask**, or **Key**) in Server Mode → Security instead.
6. Tap **Start Server**.  

---

### Receiving Audio (Client Mode)  
1. Launch the app and select **Receive (Client)**.  
2. The app will automatically search for active servers on the network.  
3. Select a server from the list to connect. If it's password-protected, you'll be prompted for the key.  
4. **Fallback (Manual IP)**: If your router blocks discovery, type the server's IP address into the manual input field. The app will automatically configure the correct connection mode.
5. If the server is already streaming to someone else in Unicast, the app reports *"That server is already streaming to another device"* right away and returns to the list.

---

## Automation commands

Commands reach the app as a URI (`wifiaudio://<action>?<options>&token=<token>`, for NFC tags, links and automation apps) or as a broadcast (`am broadcast -a com.cuscus.wifiaudiostreaming.action.<ACTION> -n com.cuscus.wifiaudiostreaming/.scripting.ScriptCommandReceiver -e <option> <value> ... -e token <token>`). *Automation & Scripting* in the app builds both, token included, and keeps a library of saved commands. A command without the right token is refused, and so is every command while automation is off.

Actions: `server` (start the server), `connect`, `stop`, `toggle` (stop if streaming, otherwise start the server), `set` (change saved settings), `usb`.

**With WFAS v3 (default)**

| Action | Options |
|---|---|
| `server`, `toggle` | `internal`, `mic`, `samplerate`, `channels`, `buffer`, `multicast`, `codec` (`pcm`/`opus`), `opuskbps` (32-510), `opusframe` (120/240/480/960), `latency` (20-1000 ms), `sync`, `rtp`, `rtpport`, `http`, `httpport`, `snapcast`, `snapcastport`, `snapcastctrlport`, `snapcastcodec`, `iface`, `usb`, `usblatency`, `wfasmode` |
| `connect` | `pair` (the name of a paired server as the app shows it, or `last`; default `last`), `ip` (optional, local network only), `clientmic`, `usb`, `usblatency` |
| `set` | `internal`, `mic`, `samplerate`, `channels`, `buffer`, `multicast`, `codec`, `opuskbps`, `opusframe`, `latency`, `sync`, `rtp`, `rtpport`, `http`, `httpport`, `httpsafari`, `iface`, `clientip`, `clientmic`, `autoconnect`, `connsound`, `discsound`, `usb`, `usblatency`, `wfasmode` |
| `usb` | `usb`, `usblatency`, `wfasmode` |
| `stop` | none |

The stream options of `server` (`codec`, `opuskbps`, `opusframe`, `latency`, `sync`) hold for that start only; `set` saves them.

What a v3 command never does, by design:
* Choose a server by address alone. A server is chosen by its pairing; `ip` only tells where to look, must be on the local network, and the server answering there must be the one named. A name that matches more than one pairing, a paused pairing, or several pairings with none named and none played yet: the command is refused, it never guesses.
* Carry a secret. There is no key, code or PIN option.
* Pair, remove a pairing, change what a pairing may do, open the server to new devices, change whether pairing asks first, or switch the app to WFAS v2. Those stay in the app, in front of you.

A v3 command with a WFAS v2 option (`port`, `micport`, `authmode`, `authkey`), an option that its action does not take, an unknown option or a value out of range is refused as a whole, never run in part, with a notice that names the options (never their values). Extras with a dot in their name (`android.intent.extra.*`, an automation app's own) are ignored.

Starting a server and connecting need the app on screen (screen capture consent, microphone, foreground services): commands that arrive in the background open it, and when Android does not allow that, a notice waits for one tap. It expires after five minutes. Notices show only their title on the lock screen.

**With WFAS v2 (legacy)**

While WFAS v2 is on, commands work as they always did, including `ip`, `port`, `micport`, `authmode` and `authkey`; a value out of range reads as absent and the saved setting stands. A v2 command that carries WFAS v3 options is refused. A key in a command travels in clear text wherever the command goes (an NFC tag, a shared link): prefer WFAS v3.

---

## 🛠️ Building from Source  

To build the project from source code:  

```bash
git clone https://github.com/marcomorosi06/WiFiAudioStreaming-Android.git
```  

Open the project with [Android Studio](https://developer.android.com/studio?hl=en), sync the Gradle dependencies, and run.

```bash
./gradlew assembleDebug
```  

### Licences, checked by every build

- **`verifyLicenceCopies`**, on every build: each licence text in
  [`app/src/main/assets/licenses/`](app/src/main/assets/licenses) is the
  upstream file pinned (repository, commit, SHA-256) in
  [`scripts/licence-copies.lock`](scripts/licence-copies.lock), and is listed
  in its `files.txt` and named in its `README.txt`. To compare them with
  upstream too: `python3 -I scripts/check-licence-copies.py --online`.
- **`checkLicenceInventory`**, before the release APK is packaged: every
  library of the APK, with its exact version, and every native library of it
  for each ABI (`lib/<abi>/<name>.so`) is in
  [`licence-inventory.lock`](licence-inventory.lock), with texts that exist.

How releases are built, checked and signed, and how to rebuild one byte for
byte: [`BUILDING.md`](BUILDING.md). Security reports: [`SECURITY.md`](SECURITY.md).

---

## 💻 Tech Stack  
* **Language**: Kotlin  
* **UI Framework**: Jetpack Compose (Material 3 + Material 3 Expressive)  
* **Architecture**: MVVM (Model-View-ViewModel)  
* **Asynchronous Handling**: Coroutines & StateFlow  
* **Networking**: Ktor Networking (UDP/TCP sockets, HTTP Server)  
* **Audio Management**: Android `AudioRecord`, `AudioTrack`, and Hardware AAC MediaCodec APIs  
* **Cryptography**: WFAS v3: X25519 + ML-KEM-768, ChaCha20-Poly1305, HKDF-SHA256 (HACL*, libcrux, in the native module `libwfas3`). WFAS v2: HMAC-SHA256 challenge-response, ChaCha20-Poly1305, HKDF-SHA256 (Bouncy Castle)

---

## ☕ Support the Project

This project is free and open-source. If it helped you as much as it helped me, consider buying me a coffee to support its ongoing development!

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/marcomorosi)

---

# 📄 License

Copyright (c) 2025-2026 Marco Morosi and contributors.

This project is licensed under the **European Union Public Licence v1.2 (EUPL v1.2)**, except for the two sound files listed below.

You are free to:

- **Use**: use the software in any circumstances and for all usage types.
- **Modify**: adapt, transform, or modify the software.
- **Distribute**: distribute, lend, or communicate the software to the public.
- **Commercial use**: use the software for commercial purposes.

**Key Obligations:**

- **Copyleft**: If you modify and distribute the software, you must release it under the EUPL (or, where its Article 5 allows it, under a compatible licence).
- **Attribution**: You must retain all copyright, patent, and trademark notices.
- **No Warranty**: The software is provided **"as is"**, without any warranties.

For the full legal text, see the `LICENSE.md` file included in this repository or visit the [official EUPL website](https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12).

The **app** is EUPL, but the protocols are not locked up: the **WFAS v3** specification and C reference core in `app/src/main/cpp/wfas3/core` are under the **MIT License** (© 2026 Marco Morosi), with their third-party components listed in its `NOTICE`. Likewise, for the **WFAS v2 wire protocol** a C reference implementation is published separately under the permissive **MIT License** ([`wfas-protocol`](https://github.com/marcomorosi06/wfas-protocol), © 2026 Marco Morosi), so anyone — including embedded/firmware projects — can implement WFAS v2 freely. The copyleft protects this app; the protocol stays open.

**The APK.** It contains, besides the app, third-party components under their own licences (see below): almost all Apache-2.0, a few MIT and BSD-3-Clause. None is under the GPL or the LGPL, and there is no FFmpeg in it, so the APK is distributed under the **EUPL v1.2**, each component staying under its own licence. The build checks that every library and native library in the APK has its licence texts and that those texts are the upstream ones (see *Licences, checked by every build*).

**The sounds.** `app/src/main/res/raw/connection_sound.wav` and `app/src/main/res/raw/disconnection_sound.wav` are free sounds, with no restriction: they can be used, changed and redistributed, also commercially, with no attribution required.

---

# 🧩 Third-Party Software & Licenses

This app contains open-source components, each under its own licence. The
complete list, with the versions, is
**[`app/src/main/assets/licenses/README.txt`](app/src/main/assets/licenses/README.txt)**;
the full licence texts and NOTICE files they require are next to it, one file
per text, and the app shows each of them (Settings > About > *Open-source licences*).
[`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) summarises it.

Almost everything is under the Apache License 2.0 (AndroidX and Jetpack Compose,
CameraX, Kotlin, kotlinx, Ktor, ZXing, zxing-cpp, Tink, Gson and a few
annotation libraries); Bouncy Castle and SLF4J are under MIT-style licences.
Inside the native libraries: libyuv (BSD-3-Clause, in CameraX), libzueci
(BSD-3-Clause, in zxing-cpp), LLVM libc++ (Apache-2.0 with the LLVM exception),
and in `libwfas3` the WFAS v3 core, HACL*, libcrux, fiat-crypto (MIT) and
libopus (BSD-3-Clause).

> Unlike the desktop app, the Android app does **not** bundle FFmpeg: AAC
> encoding is performed by the platform's built-in `MediaCodec` API.
