/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or – as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 */

package com.cuscus.wifiaudiostreaming.scripting

import android.content.Intent
import android.net.Uri
import com.cuscus.wifiaudiostreaming.NetAddr

enum class ScriptActionType(val id: String) {
    START_SERVER("server"),
    CONNECT("connect"),
    STOP("stop"),
    TOGGLE("toggle"),
    SET("set"),
    USB("usb");

    companion object {
        fun fromId(id: String?): ScriptActionType? {
            val key = id?.lowercase()?.trim()
            return entries.find { it.id == key }
        }

        fun fromName(name: String?): ScriptActionType? {
            return entries.find { it.name.equals(name?.trim(), ignoreCase = true) }
        }
    }
}

object ScriptParams {
    const val INTERNAL = "internal"
    const val MIC = "mic"
    const val SAMPLERATE = "samplerate"
    const val CHANNELS = "channels"
    const val BUFFER = "buffer"
    const val PORT = "port"
    const val MICPORT = "micport"
    const val MULTICAST = "multicast"
    const val RTP = "rtp"
    const val RTPPORT = "rtpport"
    const val HTTP = "http"
    const val HTTPPORT = "httpport"
    const val HTTPSAFARI = "httpsafari"
    const val IFACE = "iface"
    const val IP = "ip"
    const val CLIENTMIC = "clientmic"
    const val CLIENTIP = "clientip"
    const val AUTOCONNECT = "autoconnect"
    const val CONNSOUND = "connsound"
    const val DISCSOUND = "discsound"
    const val MODE = "mode"
    const val AUTHMODE = "authmode"
    const val AUTHKEY = "authkey"
    const val USB = "usb"
    const val USBLATENCY = "usblatency"
    const val SNAPCAST = "snapcast"
    const val SNAPCASTPORT = "snapcastport"
    const val SNAPCASTCTRLPORT = "snapcastctrlport"
    const val SNAPCASTCODEC = "snapcastcodec"
    const val WFASMODE = "wfasmode"

    // WFAS v3. A v3 server is reached by its pairing, never by an address
    // alone, and its stream is described by the v3 settings, not by v2 ports.
    /** A paired server: its name as shown in the app, or "last". */
    const val PAIR = "pair"
    /** "pcm" or "opus". */
    const val CODEC = "codec"
    const val OPUSKBPS = "opuskbps"
    const val OPUSFRAME = "opusframe"
    /** The v3 latency in milliseconds (20..1000). */
    const val LATENCY = "latency"
    /** Synchronised playback across clients. */
    const val SYNC = "sync"

    /** The value of [PAIR] that names the server used last. */
    const val PAIR_LAST = "last"

    // Not a streaming parameter but the credential that authorises commands from
    // outside the process. Deliberately kept out of ALL, so no executor can
    // mistake it for a setting and no saved script carries it along.
    const val TOKEN = "token"

    // Extras arriving on a broadcast are read by name from this list, while a
    // wifiaudio:// URI carries whatever query keys it has. Anything missing here
    // is therefore silently accepted one way and silently dropped the other.
    val ALL = listOf(
        INTERNAL, MIC, SAMPLERATE, CHANNELS, BUFFER, PORT, MICPORT, MULTICAST,
        RTP, RTPPORT, HTTP, HTTPPORT, HTTPSAFARI, IFACE, IP, CLIENTMIC, CLIENTIP,
        AUTOCONNECT, CONNSOUND, DISCSOUND, MODE, AUTHMODE, AUTHKEY,
        USB, USBLATENCY, WFASMODE,
        SNAPCAST, SNAPCASTPORT, SNAPCASTCTRLPORT, SNAPCASTCODEC,
        PAIR, CODEC, OPUSKBPS, OPUSFRAME, LATENCY, SYNC
    )

    // What a single command may carry. Anything beyond is not a setting
    // someone typed: it is dropped at the door, before it can reach storage.
    const val MAX_PARAMS = 48
    const val MAX_VALUE_LENGTH = 256
    const val MAX_TOKEN_LENGTH = 256
    private const val MAX_PAIR_NAME = 64

    fun parseBool(value: String?): Boolean? {
        return when (value?.lowercase()?.trim()) {
            "true", "1", "on", "yes", "y" -> true
            "false", "0", "off", "no", "n" -> false
            else -> null
        }
    }

    fun parseInt(value: String?): Int? = value?.trim()?.toIntOrNull()

    // Values that end up on a socket or in an AudioTrack are range-checked at the
    // door. The token establishes that the command is ours; it says nothing about
    // the numbers inside being usable, and a port of 0 or a buffer of a gigabyte
    // is a crash rather than a setting.
    private val SAMPLE_RATES =
        setOf(8000, 11025, 16000, 22050, 24000, 32000, 44100, 48000, 88200, 96000, 176400, 192000)

    /** A port to connect to. */
    fun parsePort(value: String?): Int? = parseInt(value)?.takeIf { it in 1..65535 }

    /** A port to listen on: below 1024 is not ours to bind. */
    fun parseBindPort(value: String?): Int? = parseInt(value)?.takeIf { it in 1024..65535 }

    fun parseSampleRate(value: String?): Int? = parseInt(value)?.takeIf { it in SAMPLE_RATES }

    fun parseBuffer(value: String?): Int? = parseInt(value)?.takeIf { it in 64..1_048_576 }

    fun parseLatency(value: String?): Int? = parseInt(value)?.takeIf { it in 0..500 }

    fun parseChannels(value: String?): String? =
        value?.trim()?.uppercase()?.takeIf { it == "MONO" || it == "STEREO" }

    fun parseAddress(value: String?): String? =
        value?.trim()?.takeIf { NetAddr.isLiteralAddress(it) }

    // The interface name is stored and later matched against the system's
    // interfaces: only the shape of a real name, or "Auto".
    private val IFACE_NAME = Regex("[A-Za-z0-9._:-]{1,32}")

    fun parseIface(value: String?): String? =
        value?.trim()?.takeIf { it.equals("Auto", ignoreCase = true) || IFACE_NAME.matches(it) }
            ?.let { if (it.equals("Auto", ignoreCase = true)) "Auto" else it }

    /** A pairing as named in the app, or [PAIR_LAST]. No control characters. */
    fun parsePairRef(value: String?): String? {
        val v = value?.trim() ?: return null
        if (v.isEmpty() || v.length > MAX_PAIR_NAME) return null
        if (v.any { it.isISOControl() }) return null
        return if (v.equals(PAIR_LAST, ignoreCase = true)) PAIR_LAST else v
    }

    fun parseCodec(value: String?): String? =
        value?.trim()?.lowercase()?.takeIf { it == "pcm" || it == "opus" }

    fun parseOpusKbps(value: String?): Int? = parseInt(value)?.takeIf { it in 32..510 }

    fun parseOpusFrame(value: String?): Int? = parseInt(value)?.takeIf { it in setOf(120, 240, 480, 960) }

    fun parseV3Latency(value: String?): Int? = parseInt(value)?.takeIf { it in 20..1000 }

    /**
     * True when [value] is acceptable for [key]. Keys without a validator of
     * their own are free text bounded by [MAX_VALUE_LENGTH].
     */
    fun isValid(key: String, value: String?): Boolean = when (key) {
        INTERNAL, MIC, MULTICAST, RTP, HTTP, HTTPSAFARI, CLIENTMIC, AUTOCONNECT,
        CONNSOUND, DISCSOUND, USB, SNAPCAST, SYNC -> parseBool(value) != null
        SAMPLERATE -> parseSampleRate(value) != null
        CHANNELS -> parseChannels(value) != null
        BUFFER -> parseBuffer(value) != null
        PORT -> parsePort(value) != null
        MICPORT, RTPPORT, HTTPPORT, SNAPCASTPORT, SNAPCASTCTRLPORT -> parseBindPort(value) != null
        IP, CLIENTIP -> parseAddress(value) != null
        IFACE -> parseIface(value) != null
        USBLATENCY -> parseLatency(value) != null
        PAIR -> parsePairRef(value) != null
        CODEC -> parseCodec(value) != null
        OPUSKBPS -> parseOpusKbps(value) != null
        OPUSFRAME -> parseOpusFrame(value) != null
        LATENCY -> parseV3Latency(value) != null
        // The spellings ScriptExecutor.resolveWfasMode understands.
        WFASMODE -> value?.trim()?.lowercase()?.replace("_", "-") in
            setOf("always", "not-on-usb", "notonusb", "offonusb", "off")
        else -> !value.isNullOrBlank() && value.length <= MAX_VALUE_LENGTH
    }
}

data class ScriptCommand(
    val action: ScriptActionType,
    val params: Map<String, String> = emptyMap(),
    val token: String? = null,
    /**
     * Names (never values) of what arrived but is not a parameter, or was
     * over the limits. A v3 command carrying any is refused, so that a typo
     * does not run as something else; v2 keeps ignoring them, as it did.
     */
    val rejectedKeys: List<String> = emptyList()
) {

    fun toUri(): String {
        val builder = Uri.Builder()
            .scheme(SCHEME)
            .authority(action.id)
        params.filter { it.value.isNotBlank() }.forEach { (key, value) ->
            builder.appendQueryParameter(key, value)
        }
        token?.takeIf { it.isNotBlank() }?.let {
            builder.appendQueryParameter(ScriptParams.TOKEN, it)
        }
        return builder.build().toString()
    }

    fun withToken(token: String?): ScriptCommand =
        copy(token = token?.trim()?.takeIf { it.isNotBlank() })

    fun toBroadcastAction(): String = ACTION_PREFIX + action.name

    fun toAdbCommand(packageName: String): String {
        val extras = buildMap<String, String> {
            putAll(params.filter { it.value.isNotBlank() })
            token?.takeIf { it.isNotBlank() }?.let { put(ScriptParams.TOKEN, it) }
        }.entries.joinToString(" ") { (k, v) -> "-e $k \"$v\"" }
        return "am broadcast -a ${toBroadcastAction()} -n $packageName/.scripting.ScriptCommandReceiver $extras".trim()
    }

    fun bool(key: String): Boolean? = ScriptParams.parseBool(params[key])
    fun int(key: String): Int? = ScriptParams.parseInt(params[key])
    fun str(key: String): String? = params[key]?.takeIf { it.isNotBlank() }

    // Validating accessors: a value that does not pass reads as absent, so the
    // stored setting stands rather than a nonsense one taking its place.
    fun port(key: String): Int? = ScriptParams.parsePort(params[key])
    fun bindPort(key: String): Int? = ScriptParams.parseBindPort(params[key])
    fun address(key: String): String? = ScriptParams.parseAddress(params[key])
    fun sampleRate(): Int? = ScriptParams.parseSampleRate(params[ScriptParams.SAMPLERATE])
    fun buffer(): Int? = ScriptParams.parseBuffer(params[ScriptParams.BUFFER])
    fun latency(): Int? = ScriptParams.parseLatency(params[ScriptParams.USBLATENCY])
    fun channels(): String? = ScriptParams.parseChannels(params[ScriptParams.CHANNELS])
    fun iface(): String? = ScriptParams.parseIface(params[ScriptParams.IFACE])
    fun pairRef(): String? = ScriptParams.parsePairRef(params[ScriptParams.PAIR])
    fun codec(): String? = ScriptParams.parseCodec(params[ScriptParams.CODEC])
    fun opusKbps(): Int? = ScriptParams.parseOpusKbps(params[ScriptParams.OPUSKBPS])
    fun opusFrame(): Int? = ScriptParams.parseOpusFrame(params[ScriptParams.OPUSFRAME])
    fun v3Latency(): Int? = ScriptParams.parseV3Latency(params[ScriptParams.LATENCY])

    /**
     * The URI to show on screen: the token and a v2 key are masked, so a
     * glance or a screenshot does not give them away. Copying and sharing
     * use [toUri], which carries them.
     */
    fun toDisplayUri(): String {
        val masked = copy(
            params = params.mapValues { (k, v) -> if (k == ScriptParams.AUTHKEY && v.isNotBlank()) MASK else v },
            token = token?.takeIf { it.isNotBlank() }?.let { MASK }
        )
        return masked.toUri()
    }

    /** The adb command to show on screen, masked like [toDisplayUri]. */
    fun toDisplayAdbCommand(packageName: String): String = copy(
        params = params.mapValues { (k, v) -> if (k == ScriptParams.AUTHKEY && v.isNotBlank()) MASK else v },
        token = token?.takeIf { it.isNotBlank() }?.let { MASK }
    ).toAdbCommand(packageName)

    companion object {
        const val SCHEME = "wifiaudio"
        const val ACTION_PREFIX = "com.cuscus.wifiaudiostreaming.action."
        // Characters a URI keeps as they are, so the mask reads as a mask.
        private const val MASK = "****"

        /**
         * Keeps only known parameters within the limits; the names of the
         * rest go to [rejectedKeys]. Shared by URIs and broadcasts, so both
         * doors accept exactly the same thing.
         */
        internal fun build(
            action: ScriptActionType,
            raw: List<Pair<String, String?>>,
            rawToken: String?
        ): ScriptCommand {
            val params = mutableMapOf<String, String>()
            val rejected = mutableListOf<String>()
            for ((rawKey, rawValue) in raw) {
                val key = rawKey.trim().lowercase()
                if (key == ScriptParams.TOKEN) continue
                // Namespaced extras (android.intent.extra.*, a sender's own)
                // are added by the system or the automation app: not ours to
                // read, and not a reason to refuse the command.
                if (key.contains('.')) continue
                val value = rawValue?.trim()
                if (value.isNullOrEmpty()) continue
                val shownKey = key.take(32).filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                when {
                    key !in ScriptParams.ALL -> rejected += shownKey
                    value.length > ScriptParams.MAX_VALUE_LENGTH -> rejected += key
                    params.size >= ScriptParams.MAX_PARAMS -> rejected += key
                    else -> params[key] = value
                }
            }
            val token = rawToken?.trim()?.takeIf { it.isNotEmpty() && it.length <= ScriptParams.MAX_TOKEN_LENGTH }
            return ScriptCommand(action, params, token, rejected.distinct().take(8))
        }

        fun fromUri(uri: Uri): ScriptCommand? {
            val action = ScriptActionType.fromId(uri.host ?: uri.authority) ?: return null
            var token: String? = null
            val raw = mutableListOf<Pair<String, String?>>()
            val names = runCatching { uri.queryParameterNames }.getOrNull().orEmpty()
            for (key in names) {
                val value = runCatching { uri.getQueryParameter(key) }.getOrNull()
                if (key.trim().lowercase() == ScriptParams.TOKEN) token = value
                else raw += key to value
            }
            return build(action, raw, token)
        }

        fun fromIntent(intent: Intent): ScriptCommand? {
            val data = intent.data
            if (data != null && data.scheme.equals(SCHEME, ignoreCase = true)) {
                return fromUri(data)
            }
            val rawAction = intent.action ?: return null
            if (!rawAction.startsWith(ACTION_PREFIX)) return null
            val action = ScriptActionType.fromName(rawAction.removePrefix(ACTION_PREFIX)) ?: return null
            var token: String? = null
            val raw = mutableListOf<Pair<String, String?>>()
            val extras = runCatching { intent.extras }.getOrNull()
            if (extras != null) {
                // Reading one extra unparcels the whole bundle: a malformed one
                // fails here, and the command is simply not understood.
                val keys = runCatching { extras.keySet().toList() }.getOrNull() ?: return null
                for (key in keys.take(ScriptParams.MAX_PARAMS * 2)) {
                    // Only plain values: a parcelable or a bundle is not a setting.
                    val value = runCatching {
                        @Suppress("DEPRECATION")
                        when (val v = extras.get(key)) {
                            is String -> v
                            is Boolean, is Int, is Long -> v.toString()
                            else -> null
                        }
                    }.getOrNull()
                    if (key.trim().lowercase() == ScriptParams.TOKEN) token = value
                    else raw += key to value
                }
            }
            return build(action, raw, token)
        }
    }
}

data class ResolvedServerParams(
    val streamInternal: Boolean,
    val streamMic: Boolean,
    val sampleRate: Int,
    val channelConfig: String,
    val bufferSize: Int,
    val isMulticast: Boolean,
    val streamingPort: Int,
    val networkInterface: String,
    val rtpEnabled: Boolean,
    val rtpPort: Int,
    val httpEnabled: Boolean,
    val httpPort: Int,
    val dlnaEnabled: Boolean = false,
    val dlnaPort: Int = 8081,
    val dlnaFormat: String = "auto",
    val dlnaDevices: List<String> = emptyList(),
    val snapcastEnabled: Boolean = false,
    val snapcastPort: Int = com.cuscus.wifiaudiostreaming.snapcast.SnapcastDefaults.STREAM_PORT,
    val snapcastControlPort: Int = com.cuscus.wifiaudiostreaming.snapcast.SnapcastDefaults.CONTROL_PORT,
    val snapcastCodec: String = com.cuscus.wifiaudiostreaming.snapcast.SnapcastCodecs.PCM,
    val snapcastChunkMs: Int = com.cuscus.wifiaudiostreaming.snapcast.SnapcastDefaults.CHUNK_MS,
    val snapcastBufferMs: Int = com.cuscus.wifiaudiostreaming.snapcast.SnapcastDefaults.BUFFER_MS,
    val snapcastStreamName: String = com.cuscus.wifiaudiostreaming.snapcast.SnapcastDefaults.STREAM_NAME,
    val usbMode: Boolean = false,
    val usbLatencyMs: Int = 20,
    val muteRender: Boolean = true,
    val serverPersist: Boolean = false
)
