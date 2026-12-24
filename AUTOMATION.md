# Automation

Start, stop and connect the app from outside: an NFC tag, a link, a home screen shortcut, Tasker, MacroDroid or `adb`.

For everyday use you may not need this: the widget, the quick settings tiles and the shortcuts of each paired server are in the [user guide](USER_GUIDE.md#widget-tiles-and-shortcuts).

## Turn it on

Commands from outside are refused until you enable them in **Settings > Shortcuts and automation > Automation & Scripting**. The same screen builds each command for you, token included, and keeps a library of saved ones.

Every command must carry the secret token shown there, so no other app can drive the streaming. The token is sealed with an Android Keystore key that never leaves the device, and it is left out of backups and of device-to-device transfer: on a new phone, make the commands again.

## The two forms of a command

As a link, for NFC tags, shortcuts and automation apps:

```
wifiaudio://<action>?<options>&token=<token>
```

As a broadcast:

```bash
am broadcast -a com.cuscus.wifiaudiostreaming.action.<ACTION> \
  -n com.cuscus.wifiaudiostreaming/.scripting.ScriptCommandReceiver \
  -e <option> <value> -e token <token>
```

For example, to play the server used last:

```
wifiaudio://connect?pair=last&token=<token>
```

Actions: `server` (start the server), `connect`, `stop`, `toggle` (stop if streaming, otherwise start the server), `set` (change saved settings), `usb`.

## Commands with WFAS v3 (default)

| Action | Options |
|---|---|
| `server`, `toggle` | `internal`, `mic`, `samplerate`, `channels`, `buffer`, `multicast`, `codec` (`pcm`/`opus`), `opuskbps` (32-510), `opusframe` (120/240/480/960), `latency` (20-1000 ms), `sync`, `rtp`, `rtpport`, `http`, `httpport`, `snapcast`, `snapcastport`, `snapcastctrlport`, `snapcastcodec`, `iface`, `usb`, `usblatency`, `wfasmode` |
| `connect` | `pair` (the name of a paired server as the app shows it, or `last`; default `last`), `ip` (optional, local network only), `clientmic`, `usb`, `usblatency` |
| `set` | `internal`, `mic`, `samplerate`, `channels`, `buffer`, `multicast`, `codec`, `opuskbps`, `opusframe`, `latency`, `sync`, `rtp`, `rtpport`, `http`, `httpport`, `httpsafari`, `iface`, `clientip`, `clientmic`, `autoconnect`, `connsound`, `discsound`, `usb`, `usblatency`, `wfasmode` |
| `usb` | `usb`, `usblatency`, `wfasmode` |
| `stop` | none |

The stream options of `server` (`codec`, `opuskbps`, `opusframe`, `latency`, `sync`) hold for that start only; `set` saves them.

### What a v3 command never does

* Choose a server by address alone. A server is chosen by its pairing; `ip` only tells where to look, must be on the local network, and the server answering there must be the one named. A name that matches more than one pairing, a paused pairing, or several pairings with none named and none played yet: the command is refused, it never guesses.
* Carry a secret. There is no key, code or PIN option.
* Pair, remove a pairing, change what a pairing may do, open the server to new devices, change whether pairing asks first, or switch the app to WFAS v2. Those stay in the app, in front of you.

### Refused commands

A v3 command with a WFAS v2 option (`port`, `micport`, `authmode`, `authkey`), an option that its action does not take, an unknown option or a value out of range is refused as a whole, never run in part, with a notice that names the options (never their values). Extras with a dot in their name (`android.intent.extra.*`, an automation app's own) are ignored.

### Commands in the background

Starting a server and connecting need the app on screen (screen capture consent, microphone, foreground services): commands that arrive in the background open it, and when Android does not allow that, a notice waits for one tap. It expires after five minutes. Notices show only their title on the lock screen.

## Commands with WFAS v2 (legacy)

While WFAS v2 is on, commands work as they always did, including `ip`, `port`, `micport`, `authmode` and `authkey`; a value out of range reads as absent and the saved setting stands. A v2 command that carries WFAS v3 options is refused. A key in a command travels in clear text wherever the command goes (an NFC tag, a shared link): prefer WFAS v3.
