# User guide

WiFi Audio Streaming for Android. In a hurry? The [README](README.md#get-started) has the short version.

- [Sending](#sending)
- [Listening](#listening)
- [Pairing](#pairing)
- [Widget, tiles and shortcuts](#widget-tiles-and-shortcuts)
- [USB cable](#usb-cable)
- [Protocols](#protocols)
- [Older devices (WFAS v2)](#older-devices-wfas-v2)
- [Permissions](#permissions)
- [Ports](#ports)
- [Troubleshooting](#troubleshooting)

## Sending

Open **Send**, choose the source, tap **Start Server**.

- **Internal Audio** is what the phone plays. It needs Android 10 or later, and an app can refuse to be captured.
- **Microphone** can be used alone or together with it.
- **How it sounds** has four presets:

  | Preset | For |
  |---|---|
  | **Hi-Fi** | No loss, on a good Wi-Fi |
  | **Balanced** | Opus at 256 kbit/s, light on any network |
  | **Low latency** | Games and video |
  | **All together** | Every speaker in sync |

- **Target latency** is one slider: quicker on the left, steadier on the right.
- **Transmission** decides how the audio reaches the listeners. **Unicast** sends a separate stream to each device, and is needed if they send their microphone back. **Multicast** sends one stream for all, but some routers handle it badly.
- **Fine tuning** has the rest: codec, bitrate, packet length, synchronisation and who can connect.

While it streams you see who is listening, and you can change the volume of the transmission in the app or with the volume keys.

## Listening

Open **Receive** and tap a paired server. The app finds it by itself.

- **Share Microphone** sends your voice back to the server, if it allows it.
- **Dark screen** keeps the app active with the screen black, or with thin outlines. Android can slow down an app in the background, so with the screen off or another app in front the audio may have short cuts.
- **Connects by itself**: the app can go back to the last server when it answers on the network.
- If the network drops, the stream resumes by itself.
- Below the paired servers there are other sources too: a server by its address, RTP streams and Snapcast servers.

## Pairing

With WFAS v3 two devices are paired once; after that only paired devices can connect.

1. On the device that sends, tap **QR or code** or **PIN**. The code is valid for two minutes, for one device.
2. On the device that listens, tap **Pair a server**, then scan the QR code, type the code, or type the PIN.
3. With a PIN, check that both screens show the same 6 digits.

A **guest** is not saved: its access ends with the session. To remove a device, open its menu and choose **Remove**. Codes are hidden from screenshots, and the keys stay on the phone, out of backups.

## Widget, tiles and shortcuts

- **Paired servers** widget: every server on the home screen, one tap to listen, one to stop.
- **Last server** tile, plus a tile for each server (up to four; Android 13 and later can add them from the menu of a server).
- **Shortcuts**: touch and hold the icon of the app, or pin a server to the home screen from its menu.
- NFC tags, links and automation apps: see [Automation](AUTOMATION.md).

## USB cable

Connect the phone to the computer, turn on USB tethering, then **Send over USB** or **Receive over USB**. The audio goes through the cable only and Wi-Fi is not used. It works with WFAS v3 and v2.

## Protocols

WFAS is for devices with the app. The others reach everything else: turn them on in **Settings > Server protocols**. They are not encrypted and ask for no key.

### WFAS v3

The default. Low delay, pairing and encryption that is always on. Servers do not announce themselves, and the port is open only while it is used. The specification and the C core are in [`app/src/main/cpp/wfas3/core`](app/src/main/cpp/wfas3/core).

### RTP

The standard for media players. The app makes an `.sdp` file to open with VLC, Kodi or FFplay.

### HTTP

A page that plays the stream in any browser: open the address, or scan its QR code. The audio is AAC, encoded by the hardware of the phone. Browsers keep a buffer of their own, so expect 1 to 3 seconds of delay.

### DLNA

Sends the stream to AV receivers, soundbars and smart TVs, with nothing to install on them. The app finds them, agrees on the format with each one (LPCM, WAV or AAC), remembers the ones you choose and restarts them if they drop the stream. They buffer for several seconds: good for music, not for video or games.

### Snapcast

Turns the phone into a Snapcast server: every client plays the same instant. Clients find it by themselves over mDNS, including Raspberry Pi, ESP32, Home Assistant and the Snapcast apps. PCM, FLAC and Opus are available. The app can also join a Snapcast server that already exists.

## Older devices (WFAS v2)

WFAS v2 is the previous protocol, off by default. Turn it on only for devices that cannot be updated; one of the two is on at a time.

- **Finding servers**: v2 servers announce themselves on the network and appear in the list with a "v2" badge. If the router blocks the discovery, type the IP address: the app finds the right mode by itself.
- **Who can connect**: **Off** (anyone), **Ask** (you approve each device) or **Key** (a shared password, which is never sent over the network).
- **Encryption**: with a key, the audio is encrypted with ChaCha20-Poly1305, on by default. The key protects WFAS only: RTP, HTTP, DLNA and Snapcast still carry the same audio in the clear, and the app asks before starting.
- **Unicast** serves one device at a time: the others are told that the server is busy.

Two devices with incompatible versions get a clear error at once. The protocol is described in [`WFAS_PROTOCOL.md`](WFAS_PROTOCOL.md), and a small [C99 implementation](https://github.com/marcomorosi06/wfas-protocol) helps to use it on a microcontroller.

## Permissions

| Permission | Why |
|---|---|
| Screen capture | Android's way to capture the audio of other apps. Only audio is recorded, never images. Asked each time you start |
| Microphone | To send your voice |
| Camera | To scan a QR code |
| Notifications | The notification that keeps the stream alive in the background |

The full list is in the [privacy policy](Privacy_Policy.md).

## Ports

The defaults, if you have to open them in a router or a firewall.

| Port | Used by |
|---|---|
| 14114, 14115 (UDP) | WFAS v3: devices, and the multicast group |
| 9090, 9091, 9092 (UDP) | WFAS v2: audio, discovery, microphone |
| 9094 (UDP) | RTP |
| 8080 (TCP) | HTTP |
| 8081 (TCP) | DLNA |
| 1704, 1705 (TCP) | Snapcast: audio, control |

## Troubleshooting

**The server is not found.** Both devices must be on the same network, and the server must be started. Guest networks and "client isolation" on the router keep devices apart. With a VPN on, choose the right network interface in the settings. You can also use **Connect by address**.

**The audio has short cuts.** Move the target latency to the right, choose **Balanced**, or use the USB cable. When listening, keep the app on screen or use **Dark screen**.

**No sound from an app.** Some apps do not let others capture their audio. If nothing is captured at all, restart the phone.

**The delay is long.** Use WFAS with the **Low latency** preset. HTTP and DLNA always have a delay of their own.

**The app says that the versions are not compatible.** Update the app on both devices: 2.0 with WFAS v3 does not talk to 1.x unless WFAS v2 is on.

Still stuck? [Open an issue](https://github.com/marcomorosi06/WiFiAudioStreaming-Android/issues). For a security problem, write [in private](SECURITY.md#reporting-a-vulnerability) instead.
