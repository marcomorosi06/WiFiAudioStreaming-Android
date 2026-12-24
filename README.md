<div align="center">

<img src="fastlane/metadata/android/en-US/images/icon.png" alt="The icon of WiFi Audio Streaming" width="112">

# WiFi Audio Streaming for Android

**Send the sound of your phone to any device on your network, or turn the phone into a wireless speaker. No root, no account.**

<a href="https://github.com/marcomorosi06/WiFiAudioStreaming-Android/releases"><img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" alt="Get it on GitHub" height="70"></a>
<a href="https://apt.izzysoft.de/packages/com.cuscus.wifiaudiostreaming"><img src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroid.png" alt="Get it on IzzyOnDroid" height="70"></a>

[Website](https://www.marcomorosi.eu/wifi-audio-streaming/) | [User guide](USER_GUIDE.md) | [App for Windows, macOS and Linux](https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop) | [Changelog](CHANGELOG.md)

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="WiFi Audio Streaming: stream audio over your local network" width="760">

</div>

> [!NOTE]
> These pages describe version 2.0, which is still in development and brings WFAS v3. The releases you can download today still use WFAS v2.

> [!WARNING]
> **The encryption of WFAS v3 is experimental: treat it as NOT SECURE.** It has not been reviewed by any independent expert. Use the app on a network you trust or over the USB cable, never on public or shared networks. Read the full [security notice](SECURITY.md#read-this-first).

## What it does

- **Sends** what the phone plays (apps, games, music), its microphone, or both.
- **Receives** the audio of a computer or of another phone, and can send your microphone back.
- **Pairs once.** Scan a QR code, type a code or use a PIN: from then on it is one tap.
- **Reaches devices without the app**: browsers, media players, smart TVs, AV receivers and Snapcast speakers.
- **Plays in many rooms**, in sync if you want.
- **Is always at hand**: a home screen widget, quick settings tiles, shortcuts, NFC tags and automation apps.
- **Works over a USB cable** too, without using the Wi-Fi.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="The Send screen, ready to stream" width="180">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="The phone playing the audio of a computer" width="180">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" alt="The paired servers, and how to pair a new one" width="180">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" alt="Who is listening, and the sound presets" width="180">
</p>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" alt="The other protocols: RTP, HTTP, DLNA and Snapcast" width="180">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" alt="The widget, a tile and the shortcuts" width="180">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" alt="The app in different colours, and in black and white" width="180">
</p>

## Get started

You need Android 7.0 or later. Sending the audio of other apps needs Android 10 or later.

**Send from this phone**

1. Open **Send** and choose what to send: **Internal Audio**, **Microphone** or both.
2. The first time, tap **QR or code** or **PIN** to pair the other device.
3. Tap **Start Server**. Android asks to capture the screen: only the audio is used.

**Listen on this phone**

1. Open **Receive** and tap **Pair a server**, then scan the QR code shown by the other device.
2. From then on, tap the server in the list to listen.

If something does not connect, see [Troubleshooting](USER_GUIDE.md#troubleshooting).

## Ways to listen

| Protocol | Who can listen | Delay | Encrypted |
|---|---|---|---|
| **WFAS v3** (default) | This app and the desktop app, once paired | Low | Always (experimental) |
| **WFAS v2** (legacy, off by default) | Older versions of the apps, microcontrollers | Low | Optional |
| **RTP** | VLC, Kodi, FFplay | Depends on the player | No |
| **HTTP** | Any browser | 1 to 3 seconds | No |
| **DLNA** | AV receivers, soundbars, smart TVs | Several seconds | No |
| **Snapcast** | Snapcast clients: Raspberry Pi, ESP32, Home Assistant | The same in every room | No |

RTP, HTTP, DLNA and Snapcast can be turned on next to WFAS. They carry the same audio in the clear, to anyone on the network. More in the [user guide](USER_GUIDE.md#protocols).

## Documentation

| Page | What is in it |
|---|---|
| [User guide](USER_GUIDE.md) | Every function, permissions, ports, troubleshooting |
| [Automation](AUTOMATION.md) | Links, NFC tags, Tasker and MacroDroid |
| [Security](SECURITY.md) | The security notice, reporting a problem, checking a download |
| [Privacy policy](Privacy_Policy.md) | What is sent, stored, and to whom |
| [Building](BUILDING.md) | Building the app, licence checks, reproducible releases |
| [WFAS v2 protocol](WFAS_PROTOCOL.md) and [WFAS v3 core](app/src/main/cpp/wfas3/core) | The specifications, to write your own client |

## Build it

With JDK 17, the Android SDK, the NDK and CMake (exact versions in [Building](BUILDING.md)):

```bash
git clone https://github.com/marcomorosi06/WiFiAudioStreaming-Android.git
cd WiFiAudioStreaming-Android
./gradlew assembleDebug
```

Written in Kotlin with Jetpack Compose and Material 3 Expressive; WFAS v3 is a native C module.

## Support the project

The app is free, with no ads and no trackers. If it is useful to you, you can [offer me a coffee on Ko-fi](https://ko-fi.com/marcomorosi).

## License

Copyright (c) 2025-2026 Marco Morosi and contributors.

The app is under the [European Union Public Licence v1.2](LICENSE.md). The WFAS protocols are open to everyone: the WFAS v3 specification and core, and the [WFAS v2 reference implementation](https://github.com/marcomorosi06/wfas-protocol), are under the MIT License. The third-party components of the APK, the sounds and the font keep their own terms, listed in [Third-party licences](THIRD_PARTY_LICENSES.md).
