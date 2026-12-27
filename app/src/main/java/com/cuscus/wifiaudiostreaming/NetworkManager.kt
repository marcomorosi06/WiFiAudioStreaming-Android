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

package com.cuscus.wifiaudiostreaming

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.media.projection.MediaProjection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.state.updateAppWidgetState
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.*
import io.ktor.utils.io.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import com.cuscus.wifiaudiostreaming.data.SettingsDataStore
import java.net.BindException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.cancellation.CancellationException

data class ServerInfo(
    val ip: String,
    val isMulticast: Boolean,
    val port: Int,
    val hostname: String = "",
    val securityMode: String? = null,
    val encrypted: Boolean = false,
    val serverSendsMic: Boolean = false,
    val serverWantsMic: Boolean = false,
    val fromBeacon: Boolean = false,
    /** Formato audio annunciato dal server nel beacon di discovery, se presente. */
    val audioFormat: StreamAudioFormat? = null,
    /** Il beacon e' arrivato sul collegamento USB, non sulla rete Wi-Fi. */
    val viaUsb: Boolean = false,
    /** Istante dell'ultimo beacon ricevuto: serve a far scadere i server spariti. */
    val lastSeen: Long = System.currentTimeMillis()
) {
    val acceptsClientMic: Boolean get() = !fromBeacon || serverWantsMic
}

/**
 * Formato audio dichiarato da un server WFAS (campi sr/ch/bd del beacon).
 * La pipeline di riproduzione e' PCM 16 bit: qualunque altra profondita' non e'
 * riproducibile e va rifiutata invece di essere interpretata a caso.
 */
data class StreamAudioFormat(
    val sampleRate: Int,
    val channels: Int,
    val bitDepth: Int
) {
    val isPlayable: Boolean
        get() = bitDepth == 16 &&
                channels in 1..2 &&
                sampleRate in 4000..192000

    fun describe(): String = "$sampleRate Hz, " +
            (if (channels == 1) "mono" else "stereo") + ", $bitDepth bit"

    companion object {
        /** Estrae sr/ch/bd da un beacon gia' diviso su ';'. Null se assenti o non numerici. */
        fun fromBeaconParts(parts: List<String>): StreamAudioFormat? {
            val sr = parts.firstOrNull { it.startsWith("sr=") }?.removePrefix("sr=")
                ?.toFloatOrNull()?.toInt() ?: return null
            val ch = parts.firstOrNull { it.startsWith("ch=") }?.removePrefix("ch=")
                ?.toIntOrNull() ?: return null
            val bd = parts.firstOrNull { it.startsWith("bd=") }?.removePrefix("bd=")
                ?.toIntOrNull() ?: 16
            return StreamAudioFormat(sr, ch, bd)
        }
    }
}

enum class PeerRole { SENDER, RECEIVER }

data class ProtocolMismatch(
    val localVersion: Int,
    val remoteVersion: Int,
    val remoteRole: PeerRole
) {
    val localIsOutdated: Boolean get() = remoteVersion > localVersion
}

@SuppressLint("MissingPermission")
object NetworkManager {

    private const val TAG = "WFAS_DBG"

    /**
     * Un server annuncia la propria presenza ogni 3 secondi. Tolleriamo tre
     * beacon persi prima di considerarlo sparito, cosi' un pacchetto smarrito
     * non lo fa lampeggiare dentro e fuori dalla lista.
     */
    private const val DISCOVERY_TTL_MS = 10_000L
    private const val UDP_QUEUE_SLOTS = 4
    /** WFAS v3: how long the capture is left alone when it had nothing, ms. */
    private const val V3_IDLE_POLL_MS = 5L
    /** Blocks of captured audio waiting for RTP, about 1 s with blocks of 10 ms. */
    private const val RTP_QUEUE_SLOTS = 100

    // --- GESTIONE VOLUME SERVER ANDROID ---
    val serverVolume = MutableStateFlow(1.0f)
    var isServerStreaming = false

    @Volatile var activePeerIp: String? = null

    val unicastPeerConnected = MutableStateFlow(false)

    val sessionEncryptedLive = MutableStateFlow(false)

    fun sessionUsesUsb(): Boolean = UsbLink.isUsbPeer(activePeerIp)

    private fun peerHostOf(address: io.ktor.network.sockets.SocketAddress): String? =
        NetAddr.literalHost(address)
            ?: NetAddr.literalHostOfText(address.toString())
            ?: WfasPolicy.hostOf(address.toString())


    // Ogni avvio di stream (server o client) apre una generazione. Il blocco
    // finally di un job superato non deve azzerare lo stato di quello nuovo.
    @Volatile private var streamGeneration = 0L

    private fun openStreamGeneration(): Long = ++streamGeneration
    @Volatile var serverStreamsMic = false
    // --------------------------------------

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var donationTimerJob: Job? = null

    /**
     * The device name as it may appear in a beacon: the beacon is a list of
     * `;`-separated fields, so a name with a `;` in it (it is user-editable)
     * would shift every field after it, and control characters have no place
     * in a name another device will print.
     */
    private fun beaconSafeName(name: String): String =
        name.filterNot { it == ';' || it.isISOControl() }.trim().ifEmpty { "Android" }

    fun startDonationTimer(context: Context) {
        donationTimerJob?.cancel()
        val appCtx = context.applicationContext
        donationTimerJob = scope.launch {
            delay(3 * 60 * 1000L)
            com.cuscus.wifiaudiostreaming.data.SettingsDataStore(appCtx).setDonationQualified(true)
        }
    }
    fun cancelDonationTimer() { donationTimerJob?.cancel(); donationTimerJob = null }

    private var streamingJob: Job? = null
    private var listeningJob: Job? = null
    private var discoveryExpiryJob: Job? = null
    private var broadcastingJob: Job? = null
    private var originalMediaVolume: Int? = null
    private var micStreamingJob: Job? = null
    @Volatile private var rtpPcmQueue: java.util.concurrent.ArrayBlockingQueue<ByteArray>? = null

    /** Byte di audio che la coda RTP non ha accettato: il timestamp li salta. */
    private val rtpSkippedBytes = java.util.concurrent.atomic.AtomicLong(0L)

    /** Mezzo secondo di ritardo e il ritmo si rifa' da adesso, invece di rincorrere. */
    private val rtpPaceResyncNs = 500_000_000L
    private var rtpJob: Job? = null

    /** Every /stream request has its own queue: see [PcmFanOut]. */
    private val httpListeners = PcmFanOut(HTTP_QUEUE_SLOTS)
    @Volatile private var dlnaManager: DlnaSessionManager? = null
    @Volatile private var snapcastManager: com.cuscus.wifiaudiostreaming.snapcast.SnapcastSessionManager? = null
    private val snapcastLifecycleMutex = kotlinx.coroutines.sync.Mutex()
    private val dlnaLifecycleMutex = kotlinx.coroutines.sync.Mutex()
    private const val DLNA_STOP_TIMEOUT_MS = 4000L
    private const val MULTICAST_SILENCE_TIMEOUT_MS = 6000L

    /** A group silent for this long no longer keeps the phone awake; the next packet does again. */
    private const val MULTICAST_IDLE_LOCKS_MS = 5L * 60L * 1000L
    // How long an issued auth challenge stays answerable. Long enough for a round
    // trip on a bad link, short enough that an unanswered one does not linger as
    // something to answer later.
    private const val CHALLENGE_TTL_MS = 15_000L
    // Outstanding challenges are bounded, and a peer gets a new one at most this
    // often: each challenge carries an HMAC over the key, so it is a sample for
    // an offline guess, and an unbounded table is memory anyone can fill.
    private const val MAX_PENDING_CHALLENGES = 64
    private const val MIN_CHALLENGE_INTERVAL_MS = 1_000L
    private const val HTTP_MAX_CONNECTIONS = 16
    private const val HTTP_MAX_STREAMS = 4
    /** Blocks of captured audio kept for each /stream request, about 1 s with blocks of 10 ms. */
    private const val HTTP_QUEUE_SLOTS = 100
    private const val HTTP_REQUEST_TIMEOUT_MS = 5_000
    private const val HTTP_MAX_HEADERS = 64
    // Names a DNS-rebinding page cannot use: it needs a public, dotted domain
    // it controls. Local resolvers answer for these suffixes and for bare names.
    private val LOCAL_NAME_SUFFIXES = listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".localdomain")

    private fun httpHostAllowed(hostHeader: String?): Boolean {
        val raw = hostHeader?.trim()?.lowercase()?.ifBlank { null } ?: return false
        val name = when {
            raw.startsWith("[") -> raw.substringAfter('[').substringBefore(']')
            raw.count { it == ':' } == 1 -> raw.substringBefore(':')
            else -> raw
        }
        if (NetAddr.isLiteralAddress(name)) return true
        if (name == "localhost" || !name.contains('.')) return true
        return LOCAL_NAME_SUFFIXES.any { name.endsWith(it) }
    }

    val dlnaTargets: kotlinx.coroutines.flow.StateFlow<List<DlnaTargetState>>
        get() = DlnaStatus.targets

    fun dlnaClientCount(): Int = dlnaManager?.activeClientCount() ?: 0

    val snapcastSession: kotlinx.coroutines.flow.StateFlow<com.cuscus.wifiaudiostreaming.snapcast.SnapcastSessionState>
        get() = com.cuscus.wifiaudiostreaming.snapcast.SnapcastStatus.session

    fun snapcastClientCount(): Int = snapcastManager?.activeClientCount() ?: 0

    private suspend fun stopSnapcastSession() {
        snapcastLifecycleMutex.withLock { stopSnapcastSessionLocked() }
    }

    private fun stopSnapcastSessionLocked() {
        val manager = snapcastManager
        snapcastManager = null
        if (manager != null) runCatching { manager.stop() }
    }

    private suspend fun restartSnapcastSession(
        context: Context,
        config: com.cuscus.wifiaudiostreaming.snapcast.SnapcastServerConfig,
        sampleRate: Int,
        channels: Int,
        networkInterfaceName: String
    ) {
        snapcastLifecycleMutex.withLock {
            stopSnapcastSessionLocked()
            if (!config.enabled) return@withLock
            // Snapcast works on a network only: with USB mode (cable only) it stays off.
            if (UsbLink.cableOnly()) {
                AppLog.i(TAG, "[Snapcast] not started: USB mode keeps the audio on the cable")
                return@withLock
            }
            DlnaMulticastLock.install(context)
            val manager = com.cuscus.wifiaudiostreaming.snapcast.SnapcastSessionManager(
                context = context.applicationContext,
                scope = scope,
                config = config,
                sampleRate = sampleRate,
                channels = channels,
                bitDepth = 16,
                hostName = android.os.Build.MODEL ?: "Android",
                serverVersion = UpdateChecker.currentVersion(context),
                persistenceFile = java.io.File(context.filesDir, "snapcast-state.json"),
                localAddressProvider = { getLocalIpAddress(context) },
                preferredInterfaceProvider = { getWifiNetworkInterface(networkInterfaceName) }
            )
            snapcastManager = manager
            manager.start()
        }
    }

    private suspend fun stopDlnaSession() {
        dlnaLifecycleMutex.withLock { stopDlnaSessionLocked() }
    }

    private suspend fun stopDlnaSessionLocked() {
        val manager = dlnaManager
        dlnaManager = null
        if (manager != null) {
            runCatching { withTimeoutOrNull(DLNA_STOP_TIMEOUT_MS) { manager.stop() } }
        }
    }

    private suspend fun restartDlnaSession(
        context: Context,
        config: DlnaServerConfig,
        sampleRate: Int,
        channels: Int,
        networkInterfaceName: String
    ) {
        dlnaLifecycleMutex.withLock {
            stopDlnaSessionLocked()
            if (!config.enabled) return@withLock
            // DLNA works on a network only: with USB mode (cable only) it stays off.
            if (UsbLink.cableOnly()) {
                AppLog.i(TAG, "[DLNA] not started: USB mode keeps the audio on the cable")
                return@withLock
            }
            DlnaMulticastLock.install(context)
            val manager = DlnaSessionManager(
                scope = scope,
                sampleRate = sampleRate,
                channels = channels,
                mediaPort = config.port,
                preference = config.preference,
                selectedUdns = config.selectedUdns,
                streamTitle = config.title,
                localAddressProvider = { getLocalIpAddress(context) },
                preferredInterfaceProvider = { getWifiNetworkInterface(networkInterfaceName) }
            )
            dlnaManager = manager
            manager.start()
        }
    }

    @Volatile private var activeInternalRecord: AudioRecord? = null
    @Volatile private var activeMicRecord: AudioRecord? = null
    private var httpJob: Job? = null
    private var httpServerSocket: java.net.ServerSocket? = null

    private object NetworkSettings {
        const val DISCOVERY_PORT = 9091
        const val DISCOVERY_MESSAGE = "WIFI_AUDIO_STREAMER_DISCOVERY"
        const val CLIENT_HELLO_MESSAGE = "HELLO_FROM_CLIENT"
        const val INCOMPATIBLE_PREFIX = "WFAS_INCOMPATIBLE"
        const val HELLO_ACK_PREFIX = "HELLO_ACK"
        const val PENDING_MESSAGE = "WFAS_PENDING"
        const val AUTH_REQUIRED_PREFIX = "WFAS_AUTH_REQUIRED"
        const val UNAUTHORIZED_MESSAGE = "WFAS_UNAUTHORIZED"

        const val BUSY_MESSAGE = "WFAS_BUSY"
    }

    const val WFAS_PROTOCOL_VERSION = 2

    /** The saved IP version, also for a stream started from a tile, with the app closed. */
    private suspend fun applyIpFamily(context: Context) {
        val saved = SettingsDataStore(context).settingsFlow.first().ipFamily
        NetAddr.configureFamily(NetAddr.Family.fromKey(saved))
    }

    /** Where a multicast server streams to now, as text: the IPv6 group on a network without IPv4. */
    fun multicastGroupHost(networkInterfaceName: String): String = MulticastNet.audioGroupHost(
        if (UsbLink.cableOnly()) UsbLink.activeInterface()
        else MulticastNet.chooseSendInterface(getWifiNetworkInterface(networkInterfaceName)) { WfasPolicy.enabledOn(it) }
    )

    @Volatile var securityMode: String = "OFF"
    @Volatile var authKey: String = ""
    @Volatile var encryptionEnabled: Boolean = false
    fun configureSecurity(mode: String, key: String, encrypt: Boolean = false) {
        securityMode = mode; authKey = key; encryptionEnabled = encrypt
    }

    @Volatile private var audioPrewarmed = false
    fun prewarmAudio() {
        if (audioPrewarmed) return
        audioPrewarmed = true
        Thread {
            runCatching {
                val sr = 48000
                val ch = AudioFormat.CHANNEL_OUT_STEREO
                val minBuf = AudioTrack.getMinBufferSize(sr, ch, AudioFormat.ENCODING_PCM_16BIT)
                if (minBuf <= 0) return@runCatching
                val builder = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sr)
                            .setChannelMask(ch)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
                val track = builder.build()
                track.write(ByteArray(minBuf), 0, minBuf, AudioTrack.WRITE_BLOCKING)
                track.play()
                Thread.sleep(80)
                runCatching { track.stop() }
                track.release()
            }
        }.apply { isDaemon = true; start() }
    }
    // Pre-shared key used only when acting as a CLIENT (scripting). The interactive
    // client leaves this empty and gets the key from the on-connect dialog.
    @Volatile var clientPresharedKey: String = ""
    @Volatile var micSendDir: WfasCrypto.Dir? = null
    var onAuthRequest: ((peer: String) -> Boolean)? = null

    class McastSession {
        @Volatile var dir: WfasCrypto.Dir? = null
        @Volatile var beacon: ByteArray? = null
        @Volatile var epoch: Long = 0L
        @Volatile var key: String = ""
        @Volatile var beaconUrgent: Boolean = false
    }

    data class McastSnapshot(val epoch: Long, val key: String, val encrypted: Boolean)

    val mcastSession = MutableStateFlow<McastSnapshot?>(null)
    @Volatile private var mcastRekey: (suspend (String) -> Unit)? = null

    val pendingEpochMismatch = MutableStateFlow(false)
    fun clearEpochMismatch() { pendingEpochMismatch.value = false }

    @Volatile var clientKeyFromInvite: Boolean = false

    val pendingInviteRejected = MutableStateFlow(false)
    fun clearInviteRejected() { pendingInviteRejected.value = false }

    @Volatile var expectedMcastEpoch: Long? = null

    suspend fun rekeyMulticast(newKey: String): Boolean {
        val fn = mcastRekey ?: return false
        fn(newKey)
        return true
    }

    @Volatile var keyPromptEnabled: Boolean = false
    val pendingKeyRequest = MutableStateFlow<Boolean?>(null)
    private var keyDeferred: CompletableDeferred<String?>? = null
    suspend fun requestKeyFromUi(wrong: Boolean): String? {
        if (!keyPromptEnabled) return null
        val d = CompletableDeferred<String?>()
        keyDeferred = d
        pendingKeyRequest.value = wrong
        return try { d.await() } finally { pendingKeyRequest.value = null }
    }
    fun submitKey(key: String?) { keyDeferred?.complete(key); keyDeferred = null }

    @Volatile var authPromptEnabled: Boolean = false
    val pendingAuthRequest = MutableStateFlow<String?>(null)
    private var authDeferred: CompletableDeferred<Boolean>? = null
    suspend fun requestAuthFromUi(peer: String): Boolean {
        if (!authPromptEnabled) return true
        val d = CompletableDeferred<Boolean>()
        authDeferred = d
        pendingAuthRequest.value = peer
        return try {
            withTimeoutOrNull(60_000) { d.await() } ?: false
        } finally {
            pendingAuthRequest.value = null
        }
    }
    fun submitAuth(allow: Boolean) { authDeferred?.complete(allow); authDeferred = null }

    private const val MIC_HEADER_SIZE = 10
    private const val MIC_MAGIC_0: Byte = 0x57
    private const val MIC_MAGIC_1: Byte = 0x46

    private fun writeMicHeader(dst: ByteArray, seq: Int, silence: Boolean) {
        dst[0] = MIC_MAGIC_0
        dst[1] = MIC_MAGIC_1
        dst[2] = WFAS_PROTOCOL_VERSION.toByte()
        dst[3] = if (silence) 0x01 else 0x00
        dst[4] = ((seq shr 8) and 0xFF).toByte()
        dst[5] = (seq and 0xFF).toByte()
        dst[6] = 0; dst[7] = 0; dst[8] = 0; dst[9] = 0
    }

    val protocolMismatch = MutableStateFlow<ProtocolMismatch?>(null)

    private fun clientHelloMessage(): String = "${NetworkSettings.CLIENT_HELLO_MESSAGE};v=$WFAS_PROTOCOL_VERSION"
    private fun helloAckMessage(): String = "${NetworkSettings.HELLO_ACK_PREFIX};v=$WFAS_PROTOCOL_VERSION"
    private fun incompatibleMessage(): String = "${NetworkSettings.INCOMPATIBLE_PREFIX};v=$WFAS_PROTOCOL_VERSION"

    private fun parseProtocolVersion(message: String): Int =
        message.split(";").firstOrNull { it.startsWith("v=") }
            ?.removePrefix("v=")?.trim()?.toIntOrNull() ?: 0

    private fun signalProtocolMismatch(remoteVersion: Int, remoteRole: PeerRole) {
        if (protocolMismatch.value == null) {
            protocolMismatch.value =
                ProtocolMismatch(WFAS_PROTOCOL_VERSION, remoteVersion, remoteRole)
        }
    }

    private const val SILENT_PEER_TIMEOUT_MS = 6000L
    private const val OWED_BYE_TRIES = 10

    fun clearProtocolMismatch() { protocolMismatch.value = null }

    val unresponsiveServer = MutableStateFlow<String?>(null)

    fun clearUnresponsiveServer() { unresponsiveServer.value = null }

    val connectionStatus = MutableStateFlow("")
    val discoveredDevices = MutableStateFlow<Map<String, ServerInfo>>(emptyMap())
    val isStreamingCurrent = MutableStateFlow(false)
    val isMicMuted = MutableStateFlow(false)
    var autoConnectOwnsListening = false
    val lastSeenDevices = mutableMapOf<String, Pair<ServerInfo, Long>>()

    val networkRevision = MutableStateFlow(0)
    val localIpAddress = MutableStateFlow("")
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private data class BroadcastParams(
        val context: Context,
        val isMulticast: Boolean,
        val streamingPort: Int,
        val networkInterfaceName: String,
        val rtpEnabled: Boolean,
        val audioFormat: StreamAudioFormat?
    )
    private var lastBroadcastParams: BroadcastParams? = null

    private fun isTransientNetworkError(e: Throwable): Boolean {
        var cause: Throwable? = e
        var depth = 0
        while (cause != null && depth < 5) {
            when (cause) {
                is java.net.PortUnreachableException -> return true
                is java.net.NoRouteToHostException -> return true
                is java.net.SocketException -> {
                    val m = cause.message?.lowercase().orEmpty()
                    if (m.contains("enetunreach") || m.contains("network is unreachable") ||
                        m.contains("enonet") || m.contains("ehostunreach") ||
                        m.contains("no route to host") || m.contains("enetdown") ||
                        m.contains("network is down") || m.contains("eaddrnotavail") ||
                        m.contains("cannot assign requested address")
                    ) return true
                }
            }
            cause = cause.cause
            depth++
        }
        return false
    }

    private const val PLC_XFADE_FRAMES = 96

    internal fun bestContinuationFrame(ref: ShortArray, channels: Int, refFrames: Int): Int {
        if (refFrames < 4) return 0
        val lastBase = (refFrames - 1) * channels
        val prevBase = (refFrames - 2) * channels
        var best = Long.MAX_VALUE
        var bestFrame = 0
        for (f in 1 until refFrames - 2) {
            var cost = 0L
            for (c in 0 until channels) {
                val v = ref[f * channels + c].toLong() - ref[lastBase + c].toLong()
                val s = (ref[(f + 1) * channels + c] - ref[f * channels + c]).toLong() -
                        (ref[lastBase + c] - ref[prevBase + c]).toLong()
                cost += v * v + 4L * s * s
            }
            if (cost < best) { best = cost; bestFrame = f }
        }
        return bestFrame
    }

    /**
     * Riempie un buco ripetendo l'ultimo audio buono, con la giuntura scelta
     * dove si sente meno. La usa anche il client Snapcast: e' la stessa
     * mascheratura, e duplicarla vorrebbe dire farla divergere.
     */
    internal fun rampedConceal(ref: ByteArray, wantedBytes: Int, frameSize: Int): ByteArray? {
        if (frameSize <= 0) return null
        val total = wantedBytes - (wantedBytes % frameSize)
        val refUsable = ref.size - (ref.size % frameSize)
        if (total < frameSize || refUsable < frameSize * 4) return null

        val channels = (frameSize / 2).coerceAtLeast(1)
        val totalFrames = total / frameSize
        val refFrames = refUsable / frameSize

        val src = ShortArray(refUsable / 2)
        ByteBuffer.wrap(ref, 0, refUsable).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(src)

        val offset = bestContinuationFrame(src, channels, refFrames)
        val period = (2 * (refFrames - 1)).coerceAtLeast(1)
        val outFrames = totalFrames + PLC_XFADE_FRAMES
        val out = ByteArray(outFrames * frameSize)
        val dst = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()

        for (i in 0 until outFrames) {
            val p = (offset + i) % period
            val idx = if (p < refFrames) p else period - p
            val gain = if (i < totalFrames) 1f
                       else (1f - (i - totalFrames + 1).toFloat() / PLC_XFADE_FRAMES).coerceAtLeast(0f)
            val srcBase = idx * channels
            val dstBase = i * channels
            for (c in 0 until channels) {
                val s = (src[srcBase + c] * gain).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                dst.put(dstBase + c, s.toShort())
            }
        }
        return out
    }

    internal fun crossfadeIntoReal(real: ByteArray, off: Int, len: Int, tail: ByteArray, frameSize: Int): ByteArray {
        val out = real.copyOfRange(off, off + len)
        val channels = (frameSize / 2).coerceAtLeast(1)
        val n = minOf(tail.size / frameSize, len / frameSize)
        if (n <= 0) return out
        val tb = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val ob = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in 0 until n) {
            val t = (i + 1).toFloat() / (n + 1)
            for (c in 0 until channels) {
                val a = tb.get(i * channels + c).toFloat()
                val b = ob.get(i * channels + c).toFloat()
                val m = (a * (1f - t) + b * t).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                ob.put(i * channels + c, m.toShort())
            }
        }
        return out
    }

    private fun restartBroadcastOnNetworkChange() {
        val p = lastBroadcastParams ?: return
        if (broadcastingJob?.isActive != true) return
        scope.launch {
            val job = broadcastingJob
            broadcastingJob = null
            if (job != null) runCatching { job.cancelAndJoin() }
            AppLog.d(TAG, "[BROADCAST] network changed: beacon restarted on the new interface")
            startBroadcastingPresence(
                p.context, p.isMulticast, p.streamingPort,
                p.networkInterfaceName, p.rtpEnabled, p.audioFormat
            )
        }
    }

    fun startNetworkWatch(context: Context) {
        if (networkCallback != null) return
        val app = context.applicationContext
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        localIpAddress.value = getLocalIpAddress(app)
        val cb = object : ConnectivityManager.NetworkCallback() {
            private fun refresh(reason: String) {
                val ip = getLocalIpAddress(app)
                val changed = ip != localIpAddress.value
                localIpAddress.value = ip
                AppLog.d(TAG, "[NET] $reason ip=$ip changed=$changed")
                if (changed) {
                    networkRevision.value++
                    restartBroadcastOnNetworkChange()
                    Wfas3Android.networkChanged()
                }
            }
            override fun onAvailable(network: android.net.Network) = refresh("available")
            override fun onLost(network: android.net.Network) = refresh("lost")
            override fun onCapabilitiesChanged(
                network: android.net.Network,
                caps: NetworkCapabilities
            ) = refresh("caps")
            override fun onLinkPropertiesChanged(
                network: android.net.Network,
                props: android.net.LinkProperties
            ) = refresh("link")
        }
        networkCallback = cb
        runCatching { cm.registerDefaultNetworkCallback(cb) }
            .onFailure { networkCallback = null }
    }

    fun stopNetworkWatch(context: Context) {
        val cb = networkCallback ?: return
        networkCallback = null
        val cm = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    // ── Riduzione del rumore lato ricevitore (opt-in, modalita' sviluppatore) ──
    private val noiseReducer = com.cuscus.wifiaudiostreaming.dsp.NoiseReducer()
    @Volatile private var nrEnabled = false
    private var nrScratch = ShortArray(0)

    /** Modificabile a caldo: il flusso in riproduzione non va riavviato. */
    fun setNoiseReduction(enabled: Boolean, strengthPercent: Int) {
        noiseReducer.setStrength(strengthPercent.coerceIn(0, 100) / 100f)
        if (enabled && !nrEnabled) noiseReducer.reset()
        nrEnabled = enabled
        AppLog.d(TAG, "[NR] enabled=$enabled strength=$strengthPercent%")
    }

    private suspend fun prepareNoiseReducer(context: Context, sampleRate: Int, channels: Int) {
        // suspend, non runBlocking: viene chiamata da dentro una coroutine e
        // bloccare quel thread potrebbe incastrare il dispatcher.
        val s = runCatching { SettingsDataStore(context).settingsFlow.first() }.getOrNull()
        val on = s != null && s.developerMode && s.noiseReductionEnabled
        noiseReducer.init(sampleRate, channels)
        noiseReducer.setStrength((s?.noiseReductionStrength ?: 50).coerceIn(0, 100) / 100f)
        noiseReducer.reset()
        nrEnabled = on
        AppLog.d(TAG, "[NR] prepare: on=$on sr=$sampleRate ch=$channels")
    }

    /**
     * Applica il denoiser a PCM 16 bit little endian, in place.
     * Non fa nulla se disattivato: il percorso normale resta a costo zero.
     */
    private fun denoiseInPlace(buf: ByteArray, offset: Int, len: Int) {
        if (!nrEnabled || len < 2) return
        val samples = len / 2
        if (nrScratch.size < samples) nrScratch = ShortArray(samples)
        val sc = nrScratch
        var bi = offset
        for (i in 0 until samples) {
            sc[i] = ((buf[bi].toInt() and 0xFF) or (buf[bi + 1].toInt() shl 8)).toShort()
            bi += 2
        }
        noiseReducer.process(sc, 0, samples)
        bi = offset
        for (i in 0 until samples) {
            val v = sc[i].toInt()
            buf[bi] = (v and 0xFF).toByte()
            buf[bi + 1] = ((v shr 8) and 0xFF).toByte()
            bi += 2
        }
    }

    @SuppressLint("DefaultLocale", "MissingPermission")
    fun getLocalIpAddress(context: Context): String {
        UsbLink.activeInterface()?.let { iface ->
            runCatching {
                iface.inetAddresses.toList()
                    .filterIsInstance<java.net.Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress }
                    ?.hostAddress
            }.getOrNull()?.let { return it }
        }
        val family = NetAddr.preferredFamily
        if (family == NetAddr.Family.V6) lanIpv6Address(context)?.let { return it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val transportPriority = listOf(
                    NetworkCapabilities.TRANSPORT_VPN,
                    NetworkCapabilities.TRANSPORT_WIFI,
                    NetworkCapabilities.TRANSPORT_ETHERNET
                )
                for (transport in transportPriority) {
                    for (network in cm.allNetworks) {
                        val nc = cm.getNetworkCapabilities(network) ?: continue
                        if (!nc.hasTransport(transport)) continue
                        val lp = cm.getLinkProperties(network) ?: continue
                        for (la in lp.linkAddresses) {
                            val addr = la.address
                            if (NetAddr.isRealV4(addr)) {
                                return addr.hostAddress ?: continue
                            }
                        }
                    }
                }
            } catch (e: Exception) {}
        } else {
            try {
                @Suppress("DEPRECATION")
                val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                @Suppress("DEPRECATION")
                val ipAddress = wifiManager.connectionInfo.ipAddress
                if (ipAddress != 0) {
                    return String.format(
                        "%d.%d.%d.%d",
                        ipAddress and 0xff,
                        ipAddress shr 8 and 0xff,
                        ipAddress shr 16 and 0xff,
                        ipAddress shr 24 and 0xff
                    )
                }
            } catch (e: Exception) {}
        }
        if (family == NetAddr.Family.AUTO) lanIpv6Address(context)?.let { return it }
        try {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList()?.forEach { intf ->
                if (!intf.isLoopback && intf.isUp) {
                    intf.inetAddresses?.toList()?.forEach { addr ->
                        if (NetAddr.isRealV4(addr)) {
                            val h = addr.hostAddress ?: return@forEach
                            if (!UsbLink.isTetherInterfaceName(intf.name)) {
                                return h
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {}
        return NetAddr.bestLocalAddress()
    }

    /** The IPv6 address on the Wi-Fi or Ethernet network, a routable one first. */
    @SuppressLint("MissingPermission")
    private fun lanIpv6Address(context: Context): String? = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        listOf(
            NetworkCapabilities.TRANSPORT_WIFI,
            NetworkCapabilities.TRANSPORT_ETHERNET
        ).firstNotNullOfOrNull { transport ->
            cm.allNetworks
                .filter { cm.getNetworkCapabilities(it)?.hasTransport(transport) == true }
                .flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty() }
                .map { it.address }
                .filter { it is java.net.Inet6Address && !it.isLoopbackAddress }
                .maxByOrNull { NetAddr.score(it) }
                ?.hostAddress
        }
    }.getOrNull()

    /**
     * The IPv4 address of this phone on the local network that other devices
     * can reach: Wi-Fi, the hotspot it hosts, or Ethernet. VPN tunnels, mobile
     * data and USB tethering are skipped, because a link built on them opens
     * only on this phone. Null when there is no such network.
     */
    fun getLanIpv4Address(): String? {
        val skip = listOf("tun", "ppp", "ipsec", "wg", "tap", "utun", "rmnet", "ccmni", "pdp", "v4-", "dummy", "lo")
        val preferred = listOf("wlan", "swlan", "ap", "softap", "eth")
        val candidates = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { intf ->
                    val name = intf.name.lowercase()
                    intf.isUp && !intf.isLoopback && !intf.isVirtual && !intf.isPointToPoint &&
                        skip.none { name.startsWith(it) } && !UsbLink.isTetherInterfaceName(intf.name)
                }
                .flatMap { intf ->
                    intf.inetAddresses.toList()
                        .filterIsInstance<java.net.Inet4Address>()
                        .filter { it.isSiteLocalAddress }
                        .mapNotNull { addr -> addr.hostAddress?.let { intf.name.lowercase() to it } }
                }
        }.getOrDefault(emptyList())
        return candidates.firstOrNull { (name, _) -> preferred.any { name.startsWith(it) } }?.second
            ?: candidates.firstOrNull()?.second
    }

    @SuppressLint("MissingPermission")
    private fun isVpnActive(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.allNetworks.any { network ->
                cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        } catch (e: Exception) { false }
    }

    @SuppressLint("MissingPermission")
    private fun getWifiNetworkObject(context: Context): android.net.Network? {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.allNetworks.firstOrNull { network ->
                val nc = cm.getNetworkCapabilities(network) ?: return@firstOrNull false
                nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
        } catch (e: Exception) { null }
    }

    suspend fun probeIsMulticast(ip: String, port: Int): Boolean {
        return try {
            var isUnicast = false
            withTimeout(1000) { // Aspetta massimo 1 secondo
                // Closing the socket does not close its selector.
                SelectorManager(Dispatchers.IO).use { selector ->
                    aSocket(selector).udp()
                        .bind(InetSocketAddress(NetAddr.wildcardFor(ip), 0)).use { sock ->
                        val remoteAddress = InetSocketAddress(ip, port)
                        sock.send(Datagram(buildPacket { writeText("MODE_PROBE") }, remoteAddress))
                        val ack = sock.receive()
                        if (ack.packet.readText().trim() == "UNICAST") {
                            isUnicast = true
                        }
                    }
                }
            }
            !isUnicast
        } catch (e: Exception) {
            true // Se va in timeout, assumiamo Multicast
        }
    }

    private fun CoroutineScope.launchRtpSidecar(
        sampleRate: Int,
        channels: Int,
        port: Int,
        isMulticast: Boolean,
        clientIp: String?, // Usato se siamo in Unicast
        wifiIface: NetworkInterface?
    ) = launch(Dispatchers.IO) {
        // Unicast RTP goes to the connected client only. Without its address the
        // old fallback was the limited broadcast address, which handed the audio
        // to every host on the segment.
        if (!isMulticast && clientIp.isNullOrBlank()) {
            AppLog.w(TAG, "[RTP] unicast without a client address: RTP stream not started")
            return@launch
        }
        // USB mode is the cable only: RTP goes to a client on the cable, or to
        // the group through the cable, and not at all while the cable is not there.
        val cableOnly = UsbLink.cableOnly()
        val cable = if (cableOnly) UsbLink.activeInterface() else null
        if (cableOnly && (cable == null || (!isMulticast && !UsbLink.isUsbPeer(clientIp)))) {
            AppLog.w(TAG, "[RTP] not started: USB mode keeps the audio on the cable, and the cable or the client is not on it")
            return@launch
        }
        val queue = java.util.concurrent.ArrayBlockingQueue<ByteArray>(RTP_QUEUE_SLOTS)
        rtpPcmQueue = queue
        rtpSkippedBytes.set(0L)

        var sequenceNumber = (Math.random() * 65535).toInt()
        var rtpTimestamp = (Math.random() * Int.MAX_VALUE).toLong()
        val ssrc = (Math.random() * Int.MAX_VALUE).toLong()
        val rtpFrameBytes = channels * 2
        val rtpClockRate = sampleRate.toLong().coerceAtLeast(8000L)

        /** Quando tocca al prossimo pacchetto. 0 = non abbiamo ancora un ritmo. */
        var nextDueNs = 0L
        /** Da mettere sul primo pacchetto dopo un buco, come vuole RFC 3551. */
        var marker = false

        val groupIface = if (isMulticast) cable ?: MulticastNet.chooseSendInterface(wifiIface) else null
        val destAddress = if (isMulticast) {
            MulticastNet.audioGroup(groupIface)
        } else {
            InetAddress.getByName(requireNotNull(clientIp))
        }

        val socket = if (isMulticast) {
            MulticastSocket().applyOrClose {
                timeToLive = 4
                groupIface?.let { networkInterface = it }
            }
        } else DatagramSocket()

        try {
            while (isActive) {
                val pcmLeBytes = queue.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue

                // Quel che la coda ha buttato via non e' audio che non e'
                // esistito: e' audio che manca. Il timestamp lo salta, cosi'
                // chi ascolta vede il buco e lo copre; senza, crederebbe che
                // il flusso sia continuo e si ritroverebbe in anticipo di quel
                // tanto per tutto il resto della sessione.
                val skippedBytes = rtpSkippedBytes.getAndSet(0L)
                if (skippedBytes >= rtpFrameBytes) {
                    val skippedFrames = skippedBytes / rtpFrameBytes
                    rtpTimestamp += skippedFrames
                    if (nextDueNs != 0L) {
                        nextDueNs += skippedFrames * 1_000_000_000L / rtpClockRate
                    }
                    marker = true
                }

                val maxPayloadSize = 1400
                var offset = 0

                while (offset < pcmLeBytes.size) {
                    val chunkSize = minOf(maxPayloadSize, pcmLeBytes.size - offset)
                    val rtpPacket = ByteArray(12 + chunkSize)
                    val buf = java.nio.ByteBuffer.wrap(rtpPacket).order(java.nio.ByteOrder.BIG_ENDIAN)

                    // Header RTP
                    buf.put(0x80.toByte())
                    buf.put(if (marker) (96 or 0x80).toByte() else 96.toByte())
                    marker = false
                    buf.putShort((sequenceNumber and 0xFFFF).toShort())
                    buf.putInt((rtpTimestamp and 0xFFFFFFFFL).toInt())
                    buf.putInt((ssrc and 0xFFFFFFFFL).toInt())

                    // Conversione Little-Endian -> Big-Endian (Network Byte Order)
                    val leBuf = java.nio.ByteBuffer.wrap(pcmLeBytes, offset, chunkSize).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val beBuf = buf.asShortBuffer()
                    while (leBuf.hasRemaining()) beBuf.put(leBuf.get())

                    val samplesInChunk = chunkSize / 2 / channels

                    // Il ritmo: ogni pacchetto parte quando gli tocca.
                    //
                    // Il resto del server manda a raffica, e per WFAS va bene:
                    // il suo client sa a quale campione va suonato ogni
                    // pacchetto e ha una coda che assorbe le ondate. Un
                    // ricevitore RTP no -- RTP e' un flusso e basta, e chi lo
                    // ascolta si aspetta che arrivi al ritmo con cui si suona.
                    // Un blocco intero di pacchetti insieme, e poi silenzio
                    // fino al blocco dopo, vuol dire una coda che si svuota
                    // fino in fondo a ogni giro.
                    //
                    // Il ritmo si conta sui campioni, non sull'orologio: cosi'
                    // e' esattamente quello con cui la scheda audio li produce
                    // e non deriva. Se restiamo indietro di mezzo secondo --
                    // l'audio si e' fermato, il thread e' stato via -- si
                    // riparte da adesso invece di rincorrere il passato.
                    val nowNs = System.nanoTime()
                    if (nextDueNs == 0L || nowNs - nextDueNs > rtpPaceResyncNs) {
                        nextDueNs = nowNs
                    } else if (nextDueNs - nowNs > 1_000_000L) {
                        delay((nextDueNs - nowNs) / 1_000_000L)
                    }
                    nextDueNs += samplesInChunk * 1_000_000_000L / rtpClockRate

                    runCatching { socket.send(DatagramPacket(rtpPacket, rtpPacket.size, destAddress, port)) }

                    sequenceNumber = (sequenceNumber + 1) and 0xFFFF
                    rtpTimestamp += samplesInChunk
                    offset += chunkSize
                }
            }
        } catch (e: Exception) {
            if (e !is CancellationException) AppLog.w(TAG, "failed", e)
        } finally {
            socket.close()
            rtpPcmQueue = null
        }
    }

    private fun getAllLocalIpAddresses(): Set<String> {
        val ipSet = mutableSetOf<String>()
        try {
            NetworkInterface.getNetworkInterfaces().toList().forEach { iface ->
                iface.inetAddresses.toList().forEach { addr ->
                    if (!addr.isLoopbackAddress) {
                        val h = addr.hostAddress ?: return@forEach
                        ipSet.add(h)
                        ipSet.add(h.substringBefore('%'))
                    }
                }
            }
        } catch (e: Exception) { AppLog.w(TAG, "failed", e) }
        return ipSet
    }

    fun getWifiNetworkInterface(preferredName: String = "Auto"): NetworkInterface? {
        return try {
            if (preferredName == "Auto") {
                UsbLink.activeInterface()?.let { return it }
            }
            val interfaces = NetworkInterface.getNetworkInterfaces().toList()

            if (preferredName != "Auto") {
                // Se l'utente ha forzato una scheda, ignoriamo i filtri (fondamentale per le VPN)
                interfaces.firstOrNull { it.displayName == preferredName || it.name == preferredName }
            } else {
                val usable = interfaces.filter { isStreamingInterface(it) }
                usable.maxByOrNull { streamingInterfaceScore(it) }
                    ?: interfaces.firstOrNull { iface ->
                        runCatching {
                            iface.isUp &&
                                    !iface.isLoopback &&
                                    !iface.isVirtual &&
                                    !UsbLink.isTetherInterfaceName(iface.name) &&
                                    iface.inetAddresses.toList().any { !it.isLoopbackAddress }
                        }.getOrDefault(false)
                    }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun isStreamingInterface(iface: NetworkInterface): Boolean = runCatching {
        iface.isUp &&
                !iface.isLoopback &&
                !iface.isVirtual &&
                !UsbLink.isTetherInterfaceName(iface.name) &&
                iface.inetAddresses.toList().any {
                    !it.isLoopbackAddress && !it.isLinkLocalAddress
                }
    }.getOrDefault(false)

    private fun streamingInterfaceScore(iface: NetworkInterface): Int {
        val name = iface.name?.lowercase().orEmpty()
        var s = 0
        if (name.startsWith("wlan") || name.startsWith("wifi") || name.startsWith("ap")) s += 200
        if (name.startsWith("eth") || name.startsWith("en")) s += 120
        if (name.startsWith("rmnet") || name.startsWith("ccmni") ||
            name.startsWith("pdp") || name.startsWith("radio")
        ) s -= 150
        if (name.startsWith("dummy") || name.startsWith("tun") ||
            name.startsWith("ppp") || name.startsWith("sit") || name.startsWith("clat")
        ) s -= 400
        if (runCatching { iface.supportsMulticast() }.getOrDefault(false)) s += 60
        if (NetAddr.interfaceHasV4(iface)) s += 80
        if (NetAddr.interfaceHasV6(iface)) s += 20
        return s
    }

    fun startListeningForDevices(context: Context, networkInterfaceName: String = "Auto") {
        if (isListeningActive()) return
        discoveredDevices.value = emptyMap()
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val multicastLock = wifiManager.createMulticastLock("wifi_audio_streaming_discovery_lock")
        multicastLock.setReferenceCounted(true)

        // Un server che sparisce senza dire BYE (app chiusa, WiFi staccato, crash)
        // resterebbe in lista per sempre. Il beacon arriva ogni 3s: dopo DISCOVERY_TTL_MS
        // senza notizie lo consideriamo andato.
        // One loop at a time: started again at every search and never stopped, they
        // added up. It ends by itself once the search is over and the list is empty.
        discoveryExpiryJob?.cancel()
        discoveryExpiryJob = scope.launch {
            while (isActive) {
                delay(2000)
                if (!isListeningActive() && discoveredDevices.value.isEmpty()) break
                val now = System.currentTimeMillis()
                val current = discoveredDevices.value
                val alive = current.filterValues { now - it.lastSeen <= DISCOVERY_TTL_MS }
                if (alive.size != current.size) {
                    val gone = current.keys - alive.keys
                    AppLog.d(TAG, "[DISCOVERY] expired (no beacon for ${DISCOVERY_TTL_MS}ms): $gone")
                    discoveredDevices.value = alive
                }
            }
        }

        listeningJob = scope.launch {
            multicastLock.acquire()
            try {
                while (isActive) {
                    var socket: MulticastSocket? = null
                    try {
                        val localIps = getAllLocalIpAddresses()

                        socket = MulticastSocket(NetworkSettings.DISCOVERY_PORT).applyOrClose {
                            reuseAddress = true
                            getWifiNetworkInterface(networkInterfaceName)?.let { networkInterface = it }
                            MulticastNet.joinAllGroups(this)
                            soTimeout = 5000
                        }

                        val buffer = ByteArray(1024)
                        val packet = DatagramPacket(buffer, buffer.size)
                        // The groups are joined on the interfaces that are up now: a
                        // network that comes up later needs the socket opened again.
                        var lookedAt = System.currentTimeMillis()
                        var heardAt = lookedAt

                        while (isActive) {
                            try {
                                val now = System.currentTimeMillis()
                                if (now - lookedAt > 5000L) {
                                    lookedAt = now
                                    if (now - heardAt > LinkRecovery.DISCOVERY_SILENCE_MS || getAllLocalIpAddresses() != localIps) {
                                        AppLog.d(TAG, "[DISCOVERY] network changed or silent: joining the groups again")
                                        break
                                    }
                                }
                                packet.length = buffer.size
                                socket.receive(packet)
                                heardAt = System.currentTimeMillis()
                                val remoteIp = packet.address.hostAddress
                                val message = String(packet.data, 0, packet.length).trim()

                                if (remoteIp != null && remoteIp !in localIps && message.startsWith(NetworkSettings.DISCOVERY_MESSAGE)) {
                                    AppLog.d(TAG, "[DISCOVERY] Received from $remoteIp: $message")
                                    val parts = message.split(";")
                                    if (parts.size >= 4) {
                                        val hostname = parts[1]

                                        // Only the mode field marks a shutdown beacon: a host
                                        // whose name contains "BYE" is not leaving.
                                        if (parts[2] == "BYE") {
                                            AppLog.d(TAG, "[DISCOVERY] BYE from $hostname, removing from list")
                                            discoveredDevices.value = discoveredDevices.value - hostname
                                        } else {
                                            val isMulticast = parts[2].equals("MULTICAST", ignoreCase = true)
                                            val port = parts[3].toIntOrNull() ?: continue
                                            val authMode = parts.firstOrNull { it.startsWith("auth=") }
                                                ?.removePrefix("auth=")?.uppercase()
                                            val encrypted = parts.firstOrNull { it.startsWith("enc=") }
                                                ?.removePrefix("enc=") == "1"
                                            val micTok = parts.firstOrNull { it.startsWith("mic=") }?.removePrefix("mic=")
                                            val advertisedFormat = StreamAudioFormat.fromBeaconParts(parts)
                                            val serverInfo = ServerInfo(
                                                ip = remoteIp, isMulticast = isMulticast, port = port,
                                                hostname = hostname,
                                                securityMode = authMode, encrypted = encrypted,
                                                serverSendsMic = micTok?.contains("tx") == true,
                                                serverWantsMic = micTok?.contains("rx") == true,
                                                fromBeacon = true,
                                                audioFormat = advertisedFormat,
                                                viaUsb = UsbLink.isUsbPeerDetected(remoteIp),
                                                lastSeen = System.currentTimeMillis()
                                            )
                                            AppLog.d(TAG, "[DISCOVERY] Found server: hostname=$hostname ip=$remoteIp isMulticast=$isMulticast port=$port")

                                            val currentMap = discoveredDevices.value
                                            val known = currentMap[hostname]

                                            // Con la discovery dual stack lo stesso server
                                            // annuncia su IPv4 e IPv6: senza arbitrato
                                            // vincerebbe l'ultimo beacon arrivato, spesso un
                                            // link-local IPv6 verso cui la connessione fallisce.
                                            if (!MulticastNet.shouldAdoptPeer(
                                                    known?.ip, known?.lastSeen ?: 0L,
                                                    remoteIp, serverInfo.lastSeen
                                                )
                                            ) {
                                                AppLog.d(TAG, "[DISCOVERY] $hostname: keeping ${known?.ip}, ignoring $remoteIp")
                                                continue
                                            }

                                            // lastSeen cambia a ogni beacon: confrontarlo
                                            // farebbe riemettere la lista ogni 3s. Si
                                            // aggiorna quando cambia qualcosa di reale, o
                                            // periodicamente per tenere vivo il TTL.
                                            val sameData = known != null &&
                                                known.copy(lastSeen = serverInfo.lastSeen) == serverInfo
                                            val staleTimestamp = known != null &&
                                                serverInfo.lastSeen - known.lastSeen > DISCOVERY_TTL_MS / 3
                                            if (!sameData || staleTimestamp) {
                                                discoveredDevices.value = currentMap + (hostname to serverInfo)
                                            }
                                        }
                                    }
                                }
                            } catch (e: SocketTimeoutException) {
                                continue
                            } catch (e: Exception) {
                                if (e !is CancellationException) break
                            }
                        }
                    } catch (e: Exception) {
                        delay(5000)
                    } finally {
                        runCatching { socket?.let { MulticastNet.leaveAllGroups(it) } }
                        runCatching { socket?.close() }
                    }
                }
            } finally {
                if (multicastLock.isHeld) multicastLock.release()
            }
        }
    }

    fun startBroadcastingPresence(
        context: Context,
        isMulticast: Boolean,
        streamingPort: Int,
        networkInterfaceName: String = "Auto",
        rtpEnabled: Boolean = false,
        audioFormat: StreamAudioFormat? = null
    ) {
        lastBroadcastParams = BroadcastParams(
            context.applicationContext, isMulticast, streamingPort,
            networkInterfaceName, rtpEnabled, audioFormat
        )
        if (broadcastingJob?.isActive == true) return
        AppLog.d(TAG, "[BROADCAST] startBroadcastingPresence: isMulticast=$isMulticast port=$streamingPort iface=$networkInterfaceName rtp=$rtpEnabled")
        broadcastingJob = scope.launch {
            val deviceName = beaconSafeName(try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                    Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
                        ?: "${Build.MANUFACTURER} ${Build.MODEL}"
                } else {
                    "${Build.MANUFACTURER} ${Build.MODEL}"
                }
            } catch (e: Exception) { "${Build.MANUFACTURER} ${Build.MODEL}" })

            val mode = if (isMulticast) "MULTICAST" else "UNICAST"
            val protocolsStr = if (rtpEnabled) "protocols=WFAS,RTP" else "protocols=WFAS"
            val micStr = if (serverStreamsMic) ";mic=tx" else ""
            // Il formato va annunciato: senza, un ricevitore conforme non puo'
            // adottarlo e ricadrebbe sulle proprie impostazioni locali.
            val audioStr = audioFormat?.let {
                ";sr=${it.sampleRate};ch=${it.channels};bd=${it.bitDepth}"
            } ?: ""
            val staticPrefix = "${NetworkSettings.DISCOVERY_MESSAGE};$deviceName;$mode;$streamingPort;$protocolsStr$audioStr"

            val wifiIface = getWifiNetworkInterface(networkInterfaceName)

            var socket: MulticastSocket? = null
            try {
                socket = MulticastSocket().applyOrClose {
                    timeToLive = 4
                    wifiIface?.let { networkInterface = it }
                }

                while (isActive) {
                    try {
                        val encOn = encryptionEnabled && SecurityMode.requiresKey(securityMode)
                        val announcedAuth = SecurityMode.fromStringSafe(securityMode).name
                        val secStr = ";auth=$announcedAuth;enc=${if (encOn) 1 else 0}"
                        val message = "$staticPrefix$secStr$micStr"
                        val messageBytes = message.toByteArray()
                        val sent = MulticastNet.sendAll(socket, messageBytes, NetworkSettings.DISCOVERY_PORT, wifiIface) { WfasPolicy.enabledOn(it) }
                        AppLog.d(TAG, "[BROADCAST] Sent: $message  interfaces=$sent")
                    } catch (e: Exception) {
                        if (e !is CancellationException) AppLog.w(TAG, "Broadcasting error: ${e.message}")
                    }
                    delay(3000)
                }
            } catch (e: Exception) {
                if (e !is CancellationException) AppLog.w(TAG, "Broadcasting setup error: ${e.message}")
            } finally {
                socket?.close()
            }
        }
    }

    fun stopBroadcastingPresence() {
        broadcastingJob?.cancel()
        broadcastingJob = null
    }

    /**
     * Manda subito un beacon BYE: i client tolgono il server dalla lista senza
     * aspettare la scadenza. Best effort, un pacchetto perso non e' un problema
     * perche' comunque il TTL fa il resto.
     */
    fun announceServerGone(context: Context, networkInterfaceName: String = "Auto") {
        scope.launch {
            runCatching {
                val deviceName = beaconSafeName(try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
                            ?: "${Build.MANUFACTURER} ${Build.MODEL}"
                    } else {
                        "${Build.MANUFACTURER} ${Build.MODEL}"
                    }
                } catch (e: Exception) { "${Build.MANUFACTURER} ${Build.MODEL}" })

                val message = "${NetworkSettings.DISCOVERY_MESSAGE};$deviceName;BYE;0"
                val bytes = message.toByteArray()
                MulticastSocket().use { sock ->
                    sock.timeToLive = 4
                    val preferred = getWifiNetworkInterface(networkInterfaceName)
                    preferred?.let { sock.networkInterface = it }
                    repeat(2) {
                        MulticastNet.sendAll(sock, bytes, NetworkSettings.DISCOVERY_PORT, preferred)
                        delay(120)
                    }
                }
                AppLog.d(TAG, "[BROADCAST] BYE announced for '$deviceName'")
            }.onFailure { AppLog.w(TAG, "[BROADCAST] BYE not sent: ${it.message}") }
        }
    }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private fun CoroutineScope.launchMicSenderJob(
        context: Context,
        serverInfo: ServerInfo,
        sampleRate: Int,
        channelConfig: String,
        bufferSize: Int,
        micPort: Int
    ) = launch {
        var micRecord: AudioRecord? = null
        var socket: DatagramSocket? = null
        var aec: AcousticEchoCanceler? = null
        var ns: NoiseSuppressor? = null
        var agc: AutomaticGainControl? = null

        try {
            val channelConfigIn = if (channelConfig == "STEREO") AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
            val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfigIn, AudioFormat.ENCODING_PCM_16BIT)
            var micBufferSize = bufferSize.coerceAtLeast(minBufferSize)

            val frameSize = if (channelConfig == "STEREO") 4 else 2
            if (micBufferSize % frameSize != 0) {
                micBufferSize += frameSize - (micBufferSize % frameSize)
            }

            fun buildRecord(source: Int): AudioRecord? = runCatching {
                val rec = AudioRecord(source, sampleRate, channelConfigIn, AudioFormat.ENCODING_PCM_16BIT, micBufferSize)
                if (rec.state == AudioRecord.STATE_INITIALIZED) rec
                else { runCatching { rec.release() }; null }
            }.getOrNull()

            micRecord = buildRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                ?: buildRecord(MediaRecorder.AudioSource.MIC)
                ?: throw IllegalStateException("AudioRecord init failed")

            val sessionId = micRecord.audioSessionId
            if (AcousticEchoCanceler.isAvailable()) {
                aec = runCatching { AcousticEchoCanceler.create(sessionId)?.apply { enabled = true } }.getOrNull()
            }
            if (NoiseSuppressor.isAvailable()) {
                ns = runCatching { NoiseSuppressor.create(sessionId)?.apply { enabled = true } }.getOrNull()
            }
            if (AutomaticGainControl.isAvailable()) {
                agc = runCatching { AutomaticGainControl.create(sessionId)?.apply { enabled = true } }.getOrNull()
            }
            AppLog.d(TAG, "[MIC_SEND] session=$sessionId aec=${aec?.enabled} ns=${ns?.enabled} agc=${agc?.enabled}")

            // The server's address, or the group when joined from a QR code: a
            // group of the link needs the interface to go out on.
            val destinationAddress = InetAddress.getByName(serverInfo.ip)
            socket = if (destinationAddress.isMulticastAddress) MulticastSocket().applyOrClose {
                val iface = if (UsbLink.cableOnly()) UsbLink.activeInterface()
                    else MulticastNet.chooseSendInterface(getWifiNetworkInterface())
                iface?.let { networkInterface = it }
                sendBufferSize = 1 shl 20
            } else DatagramSocket().apply { sendBufferSize = 1 shl 20 }

            micRecord.startRecording()
            AppLog.d(TAG, "Sending the microphone to ${serverInfo.ip}:$micPort")

            val chunkBytes = SettingsDataStore(context).settingsFlow.first().maxPayloadBytes.coerceIn(256, 1400 - MIC_HEADER_SIZE - WfasCrypto.AEAD_OVERHEAD)
            val buffer = ByteArray(micBufferSize)
            val packetBuffer = ByteArray(MIC_HEADER_SIZE + chunkBytes)
            var seq = 0
            var lastMutedSent = false
            fun sendMicPacket(silence: Boolean, src: ByteArray?, off: Int, len: Int) {
                if (micPaused) return
                val md = micSendDir
                if (md != null) {
                    val payload = if (!silence && src != null && len > 0) src.copyOfRange(off, off + len) else ByteArray(0)
                    val enc = WfasCrypto.encryptPacket(md, seq, 0, silence, payload)
                    runCatching { socket!!.send(DatagramPacket(enc, enc.size, destinationAddress, micPort)) }
                } else {
                    writeMicHeader(packetBuffer, seq, silence)
                    val plen = if (silence) MIC_HEADER_SIZE else MIC_HEADER_SIZE + len
                    if (!silence && src != null && len > 0) System.arraycopy(src, off, packetBuffer, MIC_HEADER_SIZE, len)
                    runCatching { socket!!.send(DatagramPacket(packetBuffer, plen, destinationAddress, micPort)) }
                }
                seq = (seq + 1) and 0xFFFF
            }
            while (isActive) {
                if (isMicMuted.value) {
                    if (!lastMutedSent) {
                        sendMicPacket(true, null, 0, 0)
                        lastMutedSent = true
                    }
                    micRecord.read(buffer, 0, buffer.size)
                    continue
                }
                lastMutedSent = false
                val bytesRead = micRecord.read(buffer, 0, buffer.size)
                if (bytesRead > 0) {
                    var offset = 0
                    while (offset < bytesRead) {
                        val remaining = bytesRead - offset
                        var chunk = if (remaining > chunkBytes) chunkBytes else remaining
                        chunk -= chunk % 2
                        if (chunk <= 0) break
                        sendMicPacket(false, buffer, offset, chunk)
                        offset += chunk
                    }
                }
            }
        } catch (e: SecurityException) {
            connectionStatus.value = context.getString(R.string.status_mic_permission_denied)
        } catch (e: Exception) {
            if (e !is CancellationException) {
                connectionStatus.value = context.getString(R.string.status_mic_send_error, e.message)
            }
        } finally {
            AppLog.d(TAG, "Microphone sending stopped")
            runCatching { aec?.release() }
            runCatching { ns?.release() }
            runCatching { agc?.release() }
            runCatching { micRecord?.stop() }
            runCatching { micRecord?.release() }
            socket?.close()
        }
    }

    // =========================================================
    // FIX 2 (server side) — setupAudioRecorders viene chiamato
    // SUBITO in modalità unicast, prima di aspettare il client,
    // così i recorder sono già "caldi" quando arriva l'HELLO.
    // =========================================================
    @RequiresApi(Build.VERSION_CODES.Q)
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun startServerAudio(
        context: Context,
        projection: MediaProjection?,
        streamInternal: Boolean,
        streamMic: Boolean,
        sampleRate: Int,
        channelConfig: String,
        bufferSize: Int,
        isMulticast: Boolean,
        streamingPort: Int,
        networkInterfaceName: String = "Auto",
        rtpEnabled: Boolean = false,
        rtpPort: Int = 9094,
        httpEnabled: Boolean = false,
        httpPort: Int = 8080,
        dlnaConfig: DlnaServerConfig? = null,
        snapcastConfig: com.cuscus.wifiaudiostreaming.snapcast.SnapcastServerConfig? = null,
        muteRender: Boolean = true,
        persist: Boolean = false,
        onClientDisconnected: (() -> Unit)? = null
    ) {
        if (streamingJob?.isActive == true) return
        serverStreamsMic = streamMic
        startDonationTimer(context)
        AppLog.d(TAG, "[SERVER] startServerAudio: isMulticast=$isMulticast port=$streamingPort sr=$sampleRate ch=$channelConfig buf=$bufferSize streamInternal=$streamInternal streamMic=$streamMic")
        val serverFormat = StreamAudioFormat(
            sampleRate = sampleRate,
            channels = if (channelConfig == "STEREO") 2 else 1,
            bitDepth = 16
        )
        // WFAS v3 servers announce nothing: only paired devices look for them.
        val v3 = Wfas3Android.v3Enabled(context)
        v3Serving = v3
        if (!v3) startBroadcastingPresence(context, isMulticast, streamingPort, networkInterfaceName, rtpEnabled, serverFormat)

        // Il volume salvato serve solo se lo abbassiamo davvero: con muteRender
        // spento il ripristino nel finally non deve toccare nulla, altrimenti
        // riscriverebbe un volume che l'utente puo' aver cambiato nel frattempo.
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (streamInternal && muteRender) {
            originalMediaVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        } else {
            originalMediaVolume = null
        }

        val generation = openStreamGeneration()
        streamingJob = scope.launch {
            isServerStreaming = true
            AppLog.d(TAG, "[SERVER] streamingJob started")
            var internalRecord: AudioRecord? = null
            var micRecord: AudioRecord? = null
            var sendSocket: BoundDatagramSocket? = null
            var hasError = false
            // One for every socket of this session, closed with it: a selector left
            // open keeps its descriptors for as long as the app runs.
            val selectorManager = SelectorManager(Dispatchers.IO)

            try {
                applyIpFamily(context)
                val channelConfigIn = if (channelConfig == "STEREO") AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
                val audioFormat = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelConfigIn)
                    .build()

                val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfigIn, AudioFormat.ENCODING_PCM_16BIT)
                var safeBufferSize = bufferSize.coerceAtLeast(minBufferSize)
                val frameSize = if (channelConfig == "STEREO") 4 else 2
                if (safeBufferSize % frameSize != 0) {
                    safeBufferSize += frameSize - (safeBufferSize % frameSize)
                }

                fun setupAudioRecorders(bufSize: Int) {
                    // Twice what is read at once: a read that comes a little late
                    // finds the audio still there instead of an overrun.
                    val recordSize = if (v3) bufSize * 2 else bufSize
                    AppLog.d(TAG, "[SERVER] setupAudioRecorders: bufSize=$bufSize streamInternal=$streamInternal streamMic=$streamMic projectionNull=${projection == null}")
                    if (streamInternal && projection != null) {
                        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                            .addMatchingUsage(AudioAttributes.USAGE_GAME)
                            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                            .build()
                        activeInternalRecord = AudioRecord.Builder()
                            .setAudioFormat(audioFormat)
                            .setBufferSizeInBytes(recordSize)
                            .setAudioPlaybackCaptureConfig(config)
                            .build()
                        activeInternalRecord?.startRecording()
                        AppLog.d(TAG, "[SERVER] internalRecord state=${activeInternalRecord?.state} recordingState=${activeInternalRecord?.recordingState}")
                    }
                    if (streamMic) {
                        activeMicRecord = AudioRecord.Builder()
                            .setAudioSource(MediaRecorder.AudioSource.MIC)
                            .setAudioFormat(audioFormat)
                            .setBufferSizeInBytes(recordSize)
                            .build()
                        activeMicRecord?.startRecording()
                        AppLog.d(TAG, "[SERVER] micRecord state=${activeMicRecord?.state} recordingState=${activeMicRecord?.recordingState}")
                    }
                    if (!streamInternal && !streamMic) {
                        AppLog.w(TAG, "[SERVER] warning: no audio source enabled")
                    }
                }

                val channels = if (channelConfig == "STEREO") 2 else 1
                val wifiIface = getWifiNetworkInterface(networkInterfaceName)

                // ── Queue: producer → UDP sender ───────────────────────────────────────
                val udpAudioQueue = java.util.concurrent.ArrayBlockingQueue<Pair<ByteArray, Int>>(UDP_QUEUE_SLOTS)

                fun launchAudioProducer(): Job = launch {
                    val internalBuf = if (streamInternal) ByteArray(safeBufferSize) else null
                    val micBuf      = if (streamMic)      ByteArray(safeBufferSize) else null
                    val mixedBuf    = ByteArray(safeBufferSize)
                    val fSize       = frameSize
                    val bufMs       = (safeBufferSize.toLong() * 1000L) / (sampleRate.toLong() * channels * 2)
                    // WFAS v3 stamps a block when it is read, so it is read soon after
                    // it is there: sleeping for a whole buffer made it look late. Two
                    // sources are mixed block by block: a whole buffer is waited for,
                    // so that both have theirs.
                    val idleMs      = if (v3 && !(streamInternal && streamMic)) V3_IDLE_POLL_MS else bufMs.coerceAtLeast(10L)
                    var producerLoopCount = 0L
                    var producerTotalBytes = 0L
                    var producerDropped = 0L

                    AppLog.d(TAG, "[PRODUCER] started: streamInternal=$streamInternal projNull=${projection == null} internalRecordState=${activeInternalRecord?.state} micRecordState=${activeMicRecord?.state} safeBufferSize=$safeBufferSize bufMs=$bufMs")

                    while (isActive) {
                        val iBytes = activeInternalRecord?.read(internalBuf!!, 0, internalBuf.size, AudioRecord.READ_NON_BLOCKING) ?: 0
                        val mBytes = activeMicRecord?.read(micBuf!!, 0, micBuf.size, AudioRecord.READ_NON_BLOCKING) ?: 0

                        if (iBytes < 0) AppLog.e(TAG, "[PRODUCER] iBytes ERROR=$iBytes (AudioRecord error code)")
                        if (mBytes < 0) AppLog.e(TAG, "[PRODUCER] mBytes ERROR=$mBytes (AudioRecord error code)")

                        val ei = iBytes.coerceAtLeast(0)
                        val em = mBytes.coerceAtLeast(0)
                        if (ei == 0 && em == 0) {
                            delay(idleMs)
                            continue
                        }

                        val bothOk = streamInternal && streamMic && ei > 0 && em > 0
                        val n = when {
                            bothOk                   -> minOf(ei, em)
                            streamInternal && ei > 0 -> ei
                            streamMic      && em > 0 -> em
                            else                     -> 0
                        }
                        if (n == 0) continue
                        val aligned = n - (n % fSize)
                        if (aligned == 0) continue

                        val raw: ByteArray = if (bothOk) {
                            val iShorts = ByteBuffer.wrap(internalBuf!!, 0, aligned).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val mShorts = ByteBuffer.wrap(micBuf!!,      0, aligned).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            for (i in 0 until aligned / 2) {
                                val s = (iShorts[i].toInt() + mShorts[i].toInt())
                                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                mixedBuf[2 * i]     = (s.toInt() and 0xff).toByte()
                                mixedBuf[2 * i + 1] = (s.toInt() shr 8 and 0xff).toByte()
                            }
                            mixedBuf
                        } else if (streamInternal && ei > 0) internalBuf!! else micBuf!!

                        val vol = serverVolume.value
                        if (vol != 1.0f) {
                            val sb = ByteBuffer.wrap(raw, 0, aligned).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            for (i in 0 until aligned / 2) {
                                val s = (sb[i].toInt() * vol).toInt()
                                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                raw[2 * i]     = (s and 0xff).toByte()
                                raw[2 * i + 1] = ((s shr 8) and 0xff).toByte()
                            }
                        }

                        val chunk = raw.copyOf(aligned)
                        httpListeners.offer(chunk)
                        rtpPcmQueue?.let {
                            if (it.remainingCapacity() <= 0 || !it.offer(chunk)) {
                                rtpSkippedBytes.addAndGet(chunk.size.toLong())
                            }
                        }
                        dlnaManager?.submitPcm(chunk)
                        snapcastManager?.submitPcm(chunk)
                        // Feed ambient spectrum visualizer (server side)
                        com.cuscus.wifiaudiostreaming.dsp.AmbientSpectrumAnalyzer
                            .feedFrame(chunk, 0, aligned, channels, sampleRate)
                        if (v3) {
                            // WFAS v3 takes the audio here; the v2 queue below has no reader.
                            Wfas3Android.feedBytes(chunk, aligned, channels, sampleRate)
                            producerLoopCount++
                            producerTotalBytes += aligned
                            continue
                        }
                        var dropped = 0
                        while (udpAudioQueue.remainingCapacity() == 0) {
                            if (udpAudioQueue.poll() == null) break
                            dropped++
                        }
                        val offered = udpAudioQueue.offer(Pair(chunk, aligned))
                        producerDropped += dropped

                        producerLoopCount++
                        producerTotalBytes += aligned
                        if (producerLoopCount == 1L || producerLoopCount % 300L == 0L) {
                            AppLog.d(TAG, "[PRODUCER] loop #$producerLoopCount iBytes=$ei mBytes=$em aligned=$aligned offered=$offered queueSize=${udpAudioQueue.size} totalBytes=$producerTotalBytes dropped=$producerDropped")
                        }
                    }
                    AppLog.d(TAG, "[PRODUCER] loop ended after $producerLoopCount iterations, totalBytes=$producerTotalBytes dropped=$producerDropped")
                }

                // ── UDP SENDER ────────────────────────────────────────────────────────
                // Legge dalla coda prodotta dall'AudioProducer, incapsula nel formato
                // WFAS e invia via socket UDP. Non tocca AudioRecord direttamente.
                suspend fun streamingLoop(
                    targetAddress: SocketAddress,
                    clientAlive: java.util.concurrent.atomic.AtomicBoolean? = null,
                    sendDir: WfasCrypto.Dir? = null,
                    beacon: ByteArray? = null,
                    mcast: McastSession? = null,
                    rebind: (suspend () -> SocketAddress?)? = null,
                    // False while this stream may not leave where its socket points
                    // (USB mode without the cable, WFAS off on that network).
                    canSend: (() -> Boolean)? = null
                ) {
                    val fSz = channels * 2
                    val safeMtuSize = 1400
                    val headerSize = 10
                    var maxBytesPerPacket = SettingsDataStore(context).settingsFlow.first().maxPayloadBytes.coerceIn(256, safeMtuSize - headerSize)
                    maxBytesPerPacket -= (maxBytesPerPacket % fSz)
                    if (sendDir != null || mcast != null) {
                        maxBytesPerPacket -= WfasCrypto.AEAD_OVERHEAD
                        maxBytesPerPacket -= (maxBytesPerPacket % fSz)
                        if (maxBytesPerPacket < fSz) maxBytesPerPacket = fSz
                    }
                    var seqNumber = 0
                    var samplePosition = 0L
                    var loopCount = 0L
                    var sentPackets = 0L
                    var lastBeacon = 0L
                    var linkDown = false
                    var target = targetAddress
                    var netRev = networkRevision.value
                    var failedSends = 0
                    var lastGateRebind = 0L

                    AppLog.d(TAG, "[UDP_SENDER] streaming loop started to $target maxBytesPerPacket=$maxBytesPerPacket")

                    suspend fun tryRebind(reason: String): Boolean {
                        val fn = rebind ?: return false
                        val nt = runCatching { fn() }.getOrNull() ?: return false
                        target = nt
                        failedSends = 0
                        AppLog.i(TAG, "[UDP_SENDER] socket recreated ($reason), new target=$target")
                        return true
                    }

                    while (isActive && clientAlive?.get() != false) {
                        if (rebind != null && networkRevision.value != netRev) {
                            netRev = networkRevision.value
                            if (tryRebind("cambio di rete") && linkDown) {
                                linkDown = false
                                connectionStatus.value = context.getString(R.string.status_link_restored)
                            }
                        }
                        if (canSend != null && !canSend()) {
                            // Nothing leaves: the audio of this moment is dropped.
                            // When the cable comes back the socket moves onto it.
                            udpAudioQueue.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS)
                            val now = System.currentTimeMillis()
                            if (UsbLink.cableOnly() && UsbLink.activeInterface() != null && now - lastGateRebind >= 1000L) {
                                lastGateRebind = now
                                tryRebind("USB cable back")
                            }
                            continue
                        }
                        val beaconNow = mcast?.beacon ?: beacon
                        val beaconUrgent = mcast?.beaconUrgent == true
                        if (beaconNow != null &&
                            (beaconUrgent || System.currentTimeMillis() - lastBeacon >= 400L)
                        ) {
                            runCatching { sendSocket?.send(Datagram(buildPacket { writeFully(beaconNow) }, target)) }
                            lastBeacon = System.currentTimeMillis()
                            if (beaconUrgent) mcast?.beaconUrgent = false
                        }
                        val (pcmData, pcmLen) = udpAudioQueue.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                        loopCount++
                        try {
                            var offset = 0
                            while (offset < pcmLen) {
                                val chunkSize = minOf(maxBytesPerPacket, pcmLen - offset)
                                val activeDir = mcast?.dir ?: sendDir
                                val packet = if (activeDir != null) {
                                    val enc = WfasCrypto.encryptPacket(
                                        activeDir, seqNumber, samplePosition, false,
                                        pcmData.copyOfRange(offset, offset + chunkSize)
                                    )
                                    buildPacket { writeFully(enc) }
                                } else {
                                    buildPacket {
                                        writeByte(0x57.toByte())
                                        writeByte(0x46.toByte())
                                        writeByte(WFAS_PROTOCOL_VERSION.toByte())
                                        writeByte(0x00.toByte())
                                        writeByte((seqNumber shr 8).toByte())
                                        writeByte(seqNumber.toByte())
                                        writeInt((samplePosition and 0xFFFFFFFFL).toInt())
                                        writeFully(pcmData, offset, chunkSize)
                                    }
                                }
                                sendSocket?.send(Datagram(packet, target))
                                sentPackets++
                                if (sentPackets == 1L || sentPackets % 500L == 0L) {
                                    AppLog.d(TAG, "[UDP_SENDER] pkt #$sentPackets seq=$seqNumber chunkSize=$chunkSize to $target")
                                }
                                seqNumber = (seqNumber + 1) and 0xFFFF
                                samplePosition += (chunkSize / 2 / channels).toLong()
                                offset += chunkSize
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (isTransientNetworkError(e)) {
                                if (!linkDown) {
                                    linkDown = true
                                    AppLog.w(TAG, "[UDP_SENDER] network unreachable ($target): " +
                                            "${e.message}. Keeping the stream open until it is back.")
                                    connectionStatus.value = context.getString(R.string.status_link_lost_waiting)
                                }
                                failedSends++
                                if (failedSends >= 6) tryRebind("socket non più valido")
                                delay(500)
                                continue
                            }
                            AppLog.e(TAG, "[UDP_SENDER] error sending to $target: ${e.message}")
                            clientAlive?.set(false)
                            break
                        }
                        failedSends = 0
                        if (linkDown) {
                            linkDown = false
                            AppLog.i(TAG, "[UDP_SENDER] network back, stream resumed to $target")
                            connectionStatus.value = context.getString(R.string.status_link_restored)
                        }
                    }
                    AppLog.d(TAG, "[UDP_SENDER] streaming loop ended: sentPackets=$sentPackets loopCount=$loopCount clientAlive=${clientAlive?.get()}")
                }

                httpJob?.cancel()
                httpListeners.closeAll()
                try { httpServerSocket?.close() } catch (_: Exception) {}
                httpServerSocket = null

                if (httpEnabled) {
                    httpJob = scope.launchHttpSidecar(sampleRate, channels, httpPort)
                }

                val wfasOnNetwork = WfasPolicy.enabledOnNetwork()
                if (!wfasOnNetwork) {
                    val cableOnly = UsbLink.cableOnly()
                    val cableUp = UsbLink.isReady()
                    val summary = ProtocolStatus.summary(
                        wfas = false,
                        rtp = rtpEnabled && (!cableOnly || cableUp),
                        http = httpEnabled && (!cableOnly || cableUp),
                        dlna = dlnaConfig?.enabled == true && !cableOnly,
                        conjunction = context.getString(R.string.list_and),
                        snapcast = snapcastConfig?.enabled == true && !cableOnly
                    )
                    if (summary.isNotEmpty()) {
                        connectionStatus.value = context.getString(R.string.status_serving_protocols, summary)
                    }
                }

                scope.launch {
                    runCatching {
                        restartDlnaSession(
                            context = context,
                            config = dlnaConfig ?: DlnaServerConfig(),
                            sampleRate = sampleRate,
                            channels = channels,
                            networkInterfaceName = networkInterfaceName
                        )
                    }.onFailure { AppLog.e(TAG, "[DLNA] session start failed: ${it.message}", it) }
                }

                scope.launch {
                    runCatching {
                        restartSnapcastSession(
                            context = context,
                            config = snapcastConfig
                                ?: com.cuscus.wifiaudiostreaming.snapcast.SnapcastServerConfig(),
                            sampleRate = sampleRate,
                            channels = channels,
                            networkInterfaceName = networkInterfaceName
                        )
                    }.onFailure { AppLog.e(TAG, "[Snapcast] session start failed: ${it.message}", it) }
                }

                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val wifiNet = getWifiNetworkObject(context)
                val vpnActive = isVpnActive(context)
                val usbActive = UsbLink.isReady()

                fun applyProcessNetwork() {
                    if (usbActive) {
                        runCatching { cm.bindProcessToNetwork(null) }
                        AppLog.d(TAG, "[SERVER] USB link on, no process binding")
                    } else if (!vpnActive) {
                        wifiNet?.let { runCatching { cm.bindProcessToNetwork(it) } }
                    }
                }

                if (v3) {
                    // WFAS v3: its own engine, port and pairing. None of the v2
                    // sockets, beacons or handshakes is opened. The RTP sidecar
                    // goes to its multicast group, as v3 does not hand out the
                    // addresses of its clients.
                    applyProcessNetwork()
                    // An automation command may have asked for other v3 settings
                    // for this start only (see Wfas3Android.ServerOverride).
                    val app = Wfas3Android.withServerOverride(SettingsDataStore(context).settingsFlow.first())
                    // WFAS turned off by the user (see WfasPolicy): only the other
                    // protocols run, as with v2.
                    val wfasWanted = WfasPolicy.enabledAnywhere()
                    val srv = if (wfasWanted) Wfas3Android.startServer(context, app, isMulticast) else null
                    if (wfasWanted && srv == null) {
                        connectionStatus.value = Wfas3Android.failureText(context)
                        hasError = true
                        return@launch
                    }
                    setupAudioRecorders(safeBufferSize)
                    if (rtpEnabled) {
                        rtpJob = scope.launchRtpSidecar(
                            sampleRate = sampleRate,
                            channels = channels,
                            port = rtpPort,
                            isMulticast = true,
                            clientIp = null,
                            wifiIface = getWifiNetworkInterface(networkInterfaceName)
                        )
                    }
                    launchAudioProducer()
                    isStreamingCurrent.value = true
                    if (srv != null) connectionStatus.value = context.getString(R.string.w3_status_serving)
                    // Constant cadence also in silence: the server sends what the
                    // capture did not give, so a quiet stream looks like any other.
                    while (isActive) {
                        Wfas3Android.pace()
                        delay(10)
                    }
                    return@launch
                }

                if (isMulticast) {
                    // The interface the group stream goes out on; with USB mode, the cable only.
                    var mcastIface: java.net.NetworkInterface? = null
                    fun bindMulticastSocket(): InetSocketAddress {
                        val iface = if (UsbLink.cableOnly()) UsbLink.activeInterface()
                            else MulticastNet.chooseSendInterface(getWifiNetworkInterface(networkInterfaceName)) {
                                WfasPolicy.enabledOn(it)
                            }
                        mcastIface = iface
                        val group = MulticastNet.audioGroup(iface)
                        val v6 = group is java.net.Inet6Address
                        val host = group.hostAddress?.substringBefore('%')
                            ?: MulticastNet.audioGroupHost(iface)
                        val scoped = if (v6 && iface != null) "$host%${iface.name}" else host
                        val local = iface?.inetAddresses?.toList()
                            ?.filter { !it.isLoopbackAddress }
                            ?.firstOrNull { if (v6) it is java.net.Inet6Address else it is java.net.Inet4Address }
                            ?.hostAddress?.substringBefore('%')
                            ?: if (v6) "::" else "0.0.0.0"
                        applyProcessNetwork()
                        runCatching { sendSocket?.close() }
                        AppLog.d(TAG, "[SERVER][MULTICAST] binding the socket to $local:0 (groupV6=$v6) iface=${iface?.name}")
                        sendSocket = aSocket(selectorManager).udp().bind(InetSocketAddress(local, 0))
                        return InetSocketAddress(scoped, streamingPort)
                    }

                    val targetAddress = bindMulticastSocket()
                    AppLog.d(TAG, "[SERVER][MULTICAST] multicast mode, target=$targetAddress vpnActive=$vpnActive usbActive=$usbActive wifiNet=$wifiNet")
                    AppLog.d(TAG, "[SERVER][MULTICAST] socket bound, setupAudioRecorders...")
                    delay(500)
                    setupAudioRecorders(safeBufferSize)

                    if (rtpEnabled) {
                        rtpJob = scope.launchRtpSidecar(
                            sampleRate = sampleRate,
                            channels = channels,
                            port = rtpPort,
                            isMulticast = true,
                            clientIp = null,
                            wifiIface = wifiIface
                        )
                    }

                    launchAudioProducer()

                    val mcSec = SettingsDataStore(context).settingsFlow.first()
                    configureSecurity(mcSec.securityMode, mcSec.authKey, mcSec.encryptionEnabled)

                    val session = McastSession()
                    val store = SettingsDataStore(context)

                    suspend fun applyGroupKey(key: String) {
                        if (encryptionEnabled && SecurityMode.requiresKey(securityMode) && key.isBlank()) {
                            connectionStatus.value = context.getString(R.string.status_key_required)
                            throw IllegalStateException("encryption requested without a key")
                        }
                        if (!(encryptionEnabled && SecurityMode.requiresKey(securityMode))) {
                            session.dir = null
                            session.beacon = null
                            session.key = key
                            session.epoch = 0L
                            mcastSession.value = McastSnapshot(0L, key, false)
                            sessionEncryptedLive.value = false
                            return
                        }
                        val salt = ByteArray(WfasCrypto.SALT_BYTES)
                            .also { java.security.SecureRandom().nextBytes(it) }
                        val epoch = store.nextMcastEpoch()
                        val beaconBytes = WfasCrypto
                            .buildMcastBeacon(key, epoch, System.currentTimeMillis() / 1000, salt)
                            .toByteArray(Charsets.US_ASCII)
                        session.beacon = beaconBytes
                        session.beaconUrgent = true
                        session.dir = WfasCrypto.deriveMulticast(key, salt)
                        session.epoch = epoch
                        session.key = key
                        mcastSession.value = McastSnapshot(epoch, key, true)
                        sessionEncryptedLive.value = true
                    }

                    applyGroupKey(mcSec.authKey)

                    mcastRekey = { newKey -> applyGroupKey(newKey) }

                    try {
                        streamingLoop(
                            targetAddress,
                            mcast = session,
                            rebind = { runCatching { bindMulticastSocket() }.getOrNull() },
                            canSend = {
                                val i = mcastIface
                                i != null && WfasPolicy.enabledOn(i) && (!UsbLink.cableOnly() || MulticastNet.isUsbInterface(i))
                            }
                        )
                    } finally {
                        mcastRekey = null
                        mcastSession.value = null
                        withContext(NonCancellable) {
                            try {
                                repeat(3) {
                                    val byePacket = buildPacket { writeText("BYE") }
                                    sendSocket?.send(Datagram(byePacket, targetAddress))
                                }
                                AppLog.d(TAG, "Sent BYE to the multicast group")
                            } catch (_: Exception) {}
                        }
                    }
                } else {
                    AppLog.d(TAG, "[SERVER][UNICAST] unicast mode, listening on port $streamingPort")
                    if (wfasOnNetwork) {
                        connectionStatus.value = context.getString(R.string.status_waiting_for_client, streamingPort)
                    }
                    delay(500)
                    setupAudioRecorders(safeBufferSize)

                    val localAddress = InetSocketAddress(NetAddr.wildcardHost(), streamingPort)
                    applyProcessNetwork()
                    sendSocket = aSocket(selectorManager).udp().bind(localAddress) { reuseAddress = true }
                    AppLog.d(TAG, "[SERVER][UNICAST] UDP socket bound to $localAddress, vpnActive=$vpnActive usbActive=$usbActive wifiNet=$wifiNet")

                    // Il producer parte subito: HTTP/RTP ricevono audio anche prima che
                    // arrivi qualsiasi client UDP.
                    launchAudioProducer()

                    val sec = SettingsDataStore(context).settingsFlow.first()
                    configureSecurity(sec.securityMode, sec.authKey, sec.encryptionEnabled)
                    // A challenge belongs to the peer it was issued to, and expires on
                    // its own. A single shared slot meant the newest HELLO on the socket
                    // overwrote whatever the previous caller was still answering - and the
                    // session keys were then derived from whichever pair of nonces
                    // happened to be left in it.
                    class PendingChallenge(val cnonce: String, val snonce: String, val sproof: String, val at: Long)
                    val challenges = HashMap<String, PendingChallenge>()
                    fun challengeFor(peer: String): PendingChallenge? {
                        val now = System.currentTimeMillis()
                        challenges.entries.removeAll { now - it.value.at > CHALLENGE_TTL_MS }
                        return challenges[peer]
                    }
                    // The challenge to send in answer to a HELLO without a proof, or
                    // null to stay silent. A resent HELLO (same cnonce) gets the same
                    // challenge back, so crossing replies cannot leave the client
                    // proving a nonce the server has already replaced. A new cnonce
                    // from the same peer is answered at most once per interval, and
                    // the table never grows past its cap.
                    fun issueChallenge(peer: String, cnonce: String): PendingChallenge? {
                        val now = System.currentTimeMillis()
                        val existing = challengeFor(peer)
                        if (existing != null) {
                            if (existing.cnonce == cnonce) return existing
                            if (now - existing.at < MIN_CHALLENGE_INTERVAL_MS) return null
                        } else if (challenges.size >= MAX_PENDING_CHALLENGES) {
                            return null
                        }
                        val snonce = WfasAuth.nonceHex()
                        val fresh = PendingChallenge(cnonce, snonce, WfasAuth.proof(authKey, 'S', cnonce, snonce), now)
                        challenges[peer] = fresh
                        return fresh
                    }
                    // The nonces of the session that authenticated, kept for the key
                    // derivation below. Only ever written after a proof verified.
                    var pendCnonce = ""
                    var pendSnonce = ""
                    while (isActive) {
                        startBroadcastingPresence(context, isMulticast = false, streamingPort, networkInterfaceName, rtpEnabled, serverFormat)
                        if (wfasOnNetwork) {
                            connectionStatus.value = context.getString(R.string.status_waiting_for_client, streamingPort)
                        }

                        val clientDatagram = sendSocket.receive()
                        val rxAt = System.currentTimeMillis()
                        val clientAddress = clientDatagram.address
                        val message = clientDatagram.packet.readText().trim()
                        AppLog.d(TAG, "[SERVER][UNICAST] datagram from $clientAddress: '${WfasAuth.redactForLog(message)}'")

                        if (message == "MODE_PROBE") {
                            AppLog.d(TAG, "[SERVER][UNICAST] answering UNICAST to MODE_PROBE from $clientAddress")
                            sendSocket.send(Datagram(buildPacket { writeText("UNICAST") }, clientAddress))
                            continue
                        }

                        if (!message.startsWith(NetworkSettings.CLIENT_HELLO_MESSAGE)) {
                            AppLog.w(TAG, "[SERVER][UNICAST] message ignored (not HELLO): '${WfasAuth.redactForLog(message)}'")
                            continue
                        }

                        val peerHost = peerHostOf(clientAddress)
                        // Challenges are filed under the peer. When the address does not
                        // resolve to a literal host we still want a stable key, so the raw
                        // socket address stands in rather than one shared bucket that every
                        // unresolved peer would land in.
                        val challengeKey = peerHost ?: clientAddress.toString()
                        AppLog.d(TAG, "[SERVER][TIMING] message from $peerHost, parse+policy at +${System.currentTimeMillis() - rxAt}ms")
                        if (!WfasPolicy.enabledForPeer(peerHost)) {
                            AppLog.w(TAG, "[SERVER][UNICAST] WFAS off for peer=$peerHost " +
                                    "(usbPeer=${UsbLink.isUsbPeer(peerHost)} mode=${WfasPolicy.mode}), handshake refused")
                            sendSocket.send(Datagram(buildPacket { writeText(NetworkSettings.UNAUTHORIZED_MESSAGE) }, clientAddress))
                            continue
                        }

                        val clientVersion = parseProtocolVersion(message)
                        if (clientVersion != WFAS_PROTOCOL_VERSION) {
                            AppLog.w(TAG, "[SERVER][UNICAST] incompatible client v=$clientVersion (mine v=$WFAS_PROTOCOL_VERSION), refusing $clientAddress")
                            sendSocket.send(Datagram(buildPacket { writeText(incompatibleMessage()) }, clientAddress))
                            signalProtocolMismatch(clientVersion, PeerRole.RECEIVER)
                            continue
                        }

                        when (SecurityMode.fromStringSafe(securityMode)) {
                            SecurityMode.KEY -> {
                                val cproof = WfasAuth.getToken(message, "cproof")
                                val cnonce = WfasAuth.getToken(message, "cnonce") ?: ""
                                if (cproof == null) {
                                    val challenge = issueChallenge(challengeKey, cnonce)
                                    if (challenge == null) {
                                        AppLog.w(TAG, "[SERVER][UNICAST] challenge rate-limited for $clientAddress")
                                        continue
                                    }
                                    sendSocket.send(Datagram(buildPacket { writeText("${NetworkSettings.AUTH_REQUIRED_PREFIX};snonce=${challenge.snonce};sproof=${challenge.sproof}") }, clientAddress))
                                    continue
                                }
                                // A proof is only an answer to a challenge we issued to this
                                // peer and have not seen answered yet. Without one there is
                                // nothing to check it against, and falling back to nonces the
                                // caller supplied would check it against its own input.
                                val pending = challengeFor(challengeKey)
                                if (pending == null) {
                                    AppLog.w(TAG, "[SERVER][UNICAST] proof with no pending challenge from $clientAddress")
                                    sendSocket.send(Datagram(buildPacket { writeText(NetworkSettings.UNAUTHORIZED_MESSAGE) }, clientAddress))
                                    continue
                                }
                                val expected = WfasAuth.proof(authKey, 'C', pending.cnonce, pending.snonce)
                                if (!WfasAuth.constantTimeEquals(cproof, expected)) {
                                    AppLog.w(TAG, "[SERVER][UNICAST] auth failed for $clientAddress")
                                    sendSocket.send(Datagram(buildPacket { writeText(NetworkSettings.UNAUTHORIZED_MESSAGE) }, clientAddress))
                                    continue
                                }
                                // Single use: a replayed proof finds nothing waiting.
                                challenges.remove(challengeKey)
                                pendCnonce = pending.cnonce
                                pendSnonce = pending.snonce
                                AppLog.d(TAG, "[SERVER][UNICAST] auth OK for $clientAddress")
                            }
                            SecurityMode.ASK -> {
                                sendSocket.send(Datagram(buildPacket { writeText(NetworkSettings.PENDING_MESSAGE) }, clientAddress))
                                val keepAlive = launch {
                                    while (isActive) {
                                        delay(2000)
                                        runCatching { sendSocket.send(Datagram(buildPacket { writeText(NetworkSettings.PENDING_MESSAGE) }, clientAddress)) }
                                    }
                                }
                                val allow = try {
                                    requestAuthFromUi(clientAddress.toString())
                                } finally {
                                    keepAlive.cancel()
                                }
                                if (!allow) {
                                    sendSocket.send(Datagram(buildPacket { writeText(NetworkSettings.UNAUTHORIZED_MESSAGE) }, clientAddress))
                                    continue
                                }
                            }
                            SecurityMode.OFF -> { }
                        }

                        val encrypting = encryptionEnabled &&
                            SecurityMode.requiresKey(securityMode)
                        val sendDir: WfasCrypto.Dir? =
                            if (encrypting) WfasCrypto.deriveUnicast(authKey, pendCnonce, pendSnonce).second else null

                        activePeerIp = peerHostOf(clientAddress)
                        unicastPeerConnected.value = true
                        sessionEncryptedLive.value = sendDir != null
                        AppLog.d(TAG, "[SERVER][UNICAST] HELLO from $clientAddress, sending HELLO_ACK")
                        connectionStatus.value = context.getString(R.string.status_client_connected, clientAddress)

                        // Svuota la coda: il client riceve solo audio fresco
                        udpAudioQueue.clear()

                        val ackText = helloAckMessage() + if (encrypting) ";enc=1" else ""
                        val ackPacket = buildPacket { writeText(ackText) }
                        sendSocket.send(Datagram(ackPacket, clientAddress))
                        AppLog.d(TAG, "[SERVER][TIMING] HELLO_ACK sent to $clientAddress at +${System.currentTimeMillis() - rxAt}ms from receipt")

                        // In unicast il server serve un client solo: finche' e' occupato
                        // non deve annunciarsi, altrimenti un terzo dispositivo lo vede
                        // libero e prova a connettersi. Il beacon riparte da solo al
                        // prossimo giro del while, cioe' quando il client si stacca.
                        AppLog.d(TAG, "[SERVER][UNICAST] busy: discovery announcement paused")
                        stopBroadcastingPresence()
                        announceServerGone(context, networkInterfaceName)

                        val clientAlive = java.util.concurrent.atomic.AtomicBoolean(true)

                        if (rtpEnabled) {
                            rtpJob?.cancel()

                            val clientInetAddress = peerHostOf(clientAddress)

                            rtpJob = scope.launchRtpSidecar(
                                sampleRate = sampleRate,
                                channels = channels,
                                port = rtpPort,
                                isMulticast = false,
                                clientIp = clientInetAddress,
                                wifiIface = wifiIface
                            )
                        }

                        // While this phone has no network the session is kept, as the audio
                        // sender does: the client waits for it (LinkRecovery).
                        val homeAddress = LinkRecovery.localAddressTowards(peerHost)
                        val pingJob = launch {
                            var failures = 0
                            var downSince = 0L
                            var pingCount = 0L
                            while (isActive && clientAlive.get()) {
                                delay(1000)
                                // Back with another address: maybe another network, where the
                                // address of the client is somebody else's.
                                if (downSince != 0L) {
                                    val now = LinkRecovery.localAddressTowards(peerHost)
                                    if (now != null && now != homeAddress) {
                                        AppLog.w(TAG, "[SERVER][UNICAST] back on another address, session closed")
                                        clientAlive.set(false)
                                        break
                                    }
                                }
                                try {
                                    sendSocket.send(Datagram(buildPacket { writeText("PING") }, clientAddress))
                                    pingCount++
                                    if (pingCount == 1L || pingCount % 10L == 0L) {
                                        AppLog.d(TAG, "[SERVER][UNICAST] PING #$pingCount sent to $clientAddress failures=$failures")
                                    }
                                    failures = 0
                                    downSince = 0L
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    failures++
                                    if (downSince == 0L) downSince = System.currentTimeMillis()
                                    if (failures <= 3) AppLog.w(TAG, "[SERVER][UNICAST] PING failed ($failures): ${e.message}")
                                    if (System.currentTimeMillis() - downSince >= LinkRecovery.WINDOW_MS) clientAlive.set(false)
                                }
                            }
                        }

                        val clientByeJob = launch {
                            try {
                                while (isActive && clientAlive.get()) {
                                    val datagram = sendSocket.receive()
                                    val msg = datagram.packet.readText().trim()
                                    AppLog.d(TAG, "[SERVER][UNICAST] byeJob received: '${WfasAuth.redactForLog(msg)}' da ${datagram.address}")
                                    // Solo il client collegato puo' pilotare questa sessione:
                                    // senza questo controllo un CLIENT_BYE di un terzo
                                    // dispositivo chiuderebbe la connessione altrui.
                                    if (datagram.address != clientAddress) {
                                        if (msg.startsWith(NetworkSettings.CLIENT_HELLO_MESSAGE) || msg == "MODE_PROBE") {
                                            AppLog.w(TAG, "[SERVER][UNICAST] ${datagram.address} refused: busy with $clientAddress")
                                            runCatching {
                                                sendSocket.send(Datagram(
                                                    buildPacket { writeText(NetworkSettings.BUSY_MESSAGE) },
                                                    datagram.address
                                                ))
                                            }
                                        } else {
                                            AppLog.w(TAG, "[SERVER][UNICAST] datagram from ${datagram.address} ignored: session busy")
                                        }
                                        continue
                                    }
                                    if (msg == "CLIENT_BYE") {
                                        AppLog.d(TAG, "[SERVER][UNICAST] CLIENT_BYE received, clean disconnection")
                                        AppLog.d(TAG, "Received CLIENT_BYE from $clientAddress")
                                        clientAlive.set(false)
                                        break
                                    }
                                }
                            } catch (e: Exception) {
                                AppLog.w(TAG, "[SERVER][UNICAST] clientByeJob error: ${e.message}")
                            }
                        }

                        var clientDisconnectedUnexpectedly = false
                        try {
                            streamingLoop(clientAddress, clientAlive, sendDir)
                        } finally {
                            unicastPeerConnected.value = false
                            sessionEncryptedLive.value = false
                            clientByeJob.cancel()
                            pingJob.cancel()
                            if (clientAlive.get()) {
                                withContext(NonCancellable) {
                                    try {
                                        repeat(3) {
                                            sendSocket.send(Datagram(buildPacket { writeText("BYE") }, clientAddress))
                                        }
                                        AppLog.d(TAG, "Sent BYE to $clientAddress")
                                    } catch (_: Exception) {}
                                }
                            } else if (isActive) {
                                clientDisconnectedUnexpectedly = true
                            }
                        }
                        if (clientDisconnectedUnexpectedly) {
                            if (persist) {
                                // Persist: e' finita la sessione, non il server. Azzero lo
                                // stato del peer appena uscito e torno in cima al while, che
                                // ricomincia ad annunciarsi e aspetta il prossimo client
                                // sullo stesso socket.
                                pendCnonce = ""
                                pendSnonce = ""
                                challenges.clear()
                                activePeerIp = null
                                AppLog.d(TAG, "[SERVER][UNICAST] persist: session over, waiting for the next client")
                            } else {
                                isStreamingCurrent.value = false
                                scope.launch(Dispatchers.Main) { onClientDisconnected?.invoke() }
                                break
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (e !is CancellationException) {
                    hasError = true
                    AppLog.e(TAG, "[SERVER] fatal error: ${e.message}", e)
                    connectionStatus.value = context.getString(R.string.status_server_error, e.message)
                }
            } finally {
                AppLog.d(TAG, "[SERVER] finally: cleanup, hasError=$hasError isServerStreaming=$isServerStreaming")
                // Reset ambient visualizer so the background fades cleanly
                com.cuscus.wifiaudiostreaming.dsp.AmbientSpectrumAnalyzer.reset()
                // Se nel frattempo e' partito un altro stream questo job e' superato:
                // azzerare lo stato globale spegnerebbe quello nuovo.
                if (streamGeneration == generation) {
                    isServerStreaming = false
                    isStreamingCurrent.value = false
                }
                runCatching {
                    (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).bindProcessToNetwork(null)
                }

                try { activeInternalRecord?.stop() } catch (_: Exception) {}
                try { activeInternalRecord?.release() } catch (_: Exception) {}
                activeInternalRecord = null

                try { activeMicRecord?.stop() } catch (_: Exception) {}
                try { activeMicRecord?.release() } catch (_: Exception) {}
                activeMicRecord = null

                try { sendSocket?.close() } catch (_: Exception) {}
                runCatching { selectorManager.close() }

                originalMediaVolume?.let {
                    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0)
                    originalMediaVolume = null
                }

                if (v3) {
                    if (streamGeneration == generation) Wfas3Android.stopServer()
                } else {
                    stopBroadcastingPresence()
                    announceServerGone(context, networkInterfaceName)
                }
                if (isActive && !hasError) connectionStatus.value = context.getString(R.string.status_server_stopped)
            }
        }
    }

    // No @RequiresPermission: the microphone is optional, and its permission
    // is checked where it is opened (startMicOnce).
    fun startClient(
        context: Context,
        serverInfo: ServerInfo,
        sampleRate: Int,
        channelConfig: String,
        bufferSize: Int,
        sendMicrophone: Boolean,
        micPort: Int,
        networkInterfaceName: String = "Auto",
        connectionSoundEnabled: Boolean = true,
        disconnectionSoundEnabled: Boolean = true,
        onServerDisconnected: (() -> Unit)? = null
    ) = startClient(
        context, serverInfo, sampleRate, channelConfig, bufferSize, sendMicrophone, micPort, networkInterfaceName,
        connectionSoundEnabled, disconnectionSoundEnabled, null, onServerDisconnected
    )

    /** The talk-back waits while the server is not heard (LinkRecovery). */
    @Volatile private var micPaused = false

    /** How long the next WFAS v2 session is waited for if it is lost. */
    @Volatile var clientRecoveryWindowMs: Long = LinkRecovery.WINDOW_MS

    /** A session taken up again with a server that had ended it: no question is asked. */
    private class Renewal(val key: String, val until: Long)

    // A session closed while the network was away: its CLIENT_BYE got lost, and
    // the server keeps it, refusing everyone else. The BYE counts only from the
    // same address and port, so it is sent again from there.
    private class OwedBye(val ip: String, val port: Int, val localPort: Int)
    @Volatile private var owedBye: OwedBye? = null
    private var owedByeJob: Job? = null

    private fun oweBye(ip: String, port: Int, localPort: Int) {
        val owed = OwedBye(ip, port, localPort)
        owedBye = owed
        owedByeJob?.cancel()
        owedByeJob = scope.launch {
            val until = System.currentTimeMillis() + LinkRecovery.WINDOW_MS
            var tries = 0
            while (isActive && owedBye === owed && tries < OWED_BYE_TRIES && System.currentTimeMillis() < until) {
                delay(LinkRecovery.PROBE_INTERVAL_MS)
                val answered = runCatching {
                    SelectorManager(Dispatchers.IO).use { selector ->
                        aSocket(selector).udp().bind(InetSocketAddress(NetAddr.wildcardFor(ip), localPort)).use { s ->
                            val to = InetSocketAddress(ip, port)
                            s.send(Datagram(buildPacket { writeText("CLIENT_BYE") }, to))
                            tries++
                            s.send(Datagram(buildPacket { writeText("MODE_PROBE") }, to))
                            withTimeoutOrNull(1500) {
                                // The audio still on its way is skipped.
                                while (true) {
                                    val t = s.receive().packet.readText().trim()
                                    if (t == "UNICAST" || t == NetworkSettings.BUSY_MESSAGE) break
                                }
                                true
                            } == true
                        }
                    }
                }.getOrDefault(false)
                if (answered) break
            }
            if (owedBye === owed) owedBye = null
            AppLog.d(TAG, "[CLIENT] closing of the lost session with $ip done, tries=$tries")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startClient(
        context: Context,
        serverInfo: ServerInfo,
        sampleRate: Int,
        channelConfig: String,
        bufferSize: Int,
        sendMicrophone: Boolean,
        micPort: Int,
        networkInterfaceName: String,
        connectionSoundEnabled: Boolean,
        disconnectionSoundEnabled: Boolean,
        renewal: Renewal?,
        onServerDisconnected: (() -> Unit)?
    ) {
        // The format of this device, for a session opened again.
        val localSampleRate = sampleRate
        val localChannelConfig = channelConfig
        // ── Formato di riproduzione ───────────────────────────────────────────
        // I byte li manda il server, quindi e' il suo formato a comandare: le
        // impostazioni locali valgono solo come fallback se il beacon non lo
        // annuncia. Un formato che non sappiamo riprodurre va rifiutato, perche'
        // reinterpretarlo a caso produce solo rumore.
        val advertised = serverInfo.audioFormat
        if (advertised != null && !advertised.isPlayable) {
            AppLog.w(TAG, "[CLIENT] format not playable: ${advertised.describe()}, connection refused")
            connectionStatus.value =
                context.getString(R.string.status_unsupported_format, advertised.describe())
            isStreamingCurrent.value = false
            scope.launch(Dispatchers.Main) { onServerDisconnected?.invoke() }
            return
        }

        stopStreaming(context)
        val generation = openStreamGeneration()
        val recoveryWindowMs = clientRecoveryWindowMs
        clientRecoveryWindowMs = LinkRecovery.WINDOW_MS
        micPaused = false
        isServerStreaming = false
        activePeerIp = serverInfo.ip
        isStreamingCurrent.value = true
        startDonationTimer(context)

        micSendDir = null

        // Il microfono e' un flusso nostro in salita: resta sulle impostazioni locali.
        if (sendMicrophone && !serverInfo.acceptsClientMic) {
            AppLog.i(TAG, "[CLIENT] microphone asked but ${serverInfo.ip} announces mic without rx, not sending it")
            connectionStatus.value = context.getString(R.string.status_mic_not_accepted)
        }
        // The microphone starts only once the server has proved itself: after the
        // unicast handshake, when the session key exists, or on the first valid
        // multicast packet. Starting it earlier sent it in cleartext to a peer
        // that had not authenticated yet, and could turn out to be a rogue one.
        val micWanted = sendMicrophone && serverInfo.acceptsClientMic
        val micStarted = java.util.concurrent.atomic.AtomicBoolean(false)
        fun startMicOnce(encryptedMulticast: Boolean = false) {
            if (!micWanted || !micStarted.compareAndSet(false, true)) return
            if (encryptedMulticast) {
                // A multicast group has no per-client key, so the talk-back would
                // travel in cleartext next to an encrypted stream: fail closed.
                AppLog.i(TAG, "[CLIENT] encrypted multicast: return microphone not sent")
                connectionStatus.value = context.getString(R.string.status_mic_not_encrypted)
                return
            }
            // The microphone is the only part of the client that needs
            // RECORD_AUDIO: checked here, where it is opened.
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                connectionStatus.value = context.getString(R.string.status_mic_permission_denied)
                return
            }
            micStreamingJob = scope.launchMicSenderJob(context, serverInfo, sampleRate, channelConfig, bufferSize, micPort)
        }

        // Da qui in poi 'sampleRate' e 'channelConfig' sono quelli del flusso in arrivo.
        @Suppress("NAME_SHADOWING")
        val sampleRate = advertised?.sampleRate ?: sampleRate
        @Suppress("NAME_SHADOWING")
        val channelConfig = advertised?.let { if (it.channels == 2) "STEREO" else "MONO" } ?: channelConfig
        if (advertised != null) {
            AppLog.i(TAG, "[CLIENT] playing the format the server announced: ${advertised.describe()}")
        }

        streamingJob = scope.launch {
            val streamLocks = StreamingLocks(context, "Wfas2Client")
            var connectedSuccessfully = false
            var disconnectionSoundPlayed = false
            // Set when the server ended the session during a loss: how to open it again.
            var renew: Renewal? = null
            try {
                streamLocks.hold()
                applyIpFamily(context)
                if (!serverInfo.isMulticast) {
                    var audioTrack: AudioTrack? = null
                    var socket: BoundDatagramSocket? = null
                    var recovery: LinkRecovery? = null
                    val selectorManager = SelectorManager(Dispatchers.IO)
                    try {
                        val advSettings = SettingsDataStore(context).settingsFlow.first()
                        val channelConfigOut = if (channelConfig == "STEREO") AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
                        val frameSize = if (channelConfig == "STEREO") 4 else 2
                        val minBuffer = AudioTrack.getMinBufferSize(sampleRate, channelConfigOut, AudioFormat.ENCODING_PCM_16BIT)
                        prepareNoiseReducer(context, sampleRate, if (channelConfig == "STEREO") 2 else 1)
                        // Ultima rete: il dispositivo puo' rifiutare una combinazione
                        // che sulla carta e' valida. Meglio non riprodurre nulla.
                        if (minBuffer == AudioTrack.ERROR || minBuffer == AudioTrack.ERROR_BAD_VALUE) {
                            AppLog.e(TAG, "[CLIENT] AudioTrack does not support ${sampleRate}Hz/$channelConfig")
                            connectionStatus.value = context.getString(
                                R.string.status_unsupported_format,
                                "$sampleRate Hz, " + (if (channelConfig == "STEREO") "stereo" else "mono") + ", 16 bit"
                            )
                            isStreamingCurrent.value = false
                            withContext(Dispatchers.Main) { onServerDisconnected?.invoke() }
                            return@launch
                        }
                        val effectiveLatencyMs = UsbLink.effectiveLatencyMs(advSettings.latencyMs)
                        val targetLatencyFrames = effectiveLatencyMs * sampleRate / 1000
                        // Headroom: la coda di AudioTrack deve poter assorbire un burst senza
                        // bloccare la write, altrimenti l'arretrato migra nel socket dove non e'
                        // misurabile. Il livello reale lo tiene PlayoutGovernor scartando pacchetti.
                        val headroomFrames = sampleRate * 200 / 1000
                        var playbackBufferSize = minBuffer.coerceAtLeast((targetLatencyFrames + headroomFrames) * frameSize)
                        if (playbackBufferSize % frameSize != 0) {
                            playbackBufferSize += frameSize - (playbackBufferSize % frameSize)
                        }

                        val trackBuilder = AudioTrack.Builder()
                            .setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                    .build()
                            )
                            .setAudioFormat(
                                AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(sampleRate)
                                    .setChannelMask(channelConfigOut)
                                    .build()
                            )
                            .setBufferSizeInBytes(playbackBufferSize)
                            .setTransferMode(AudioTrack.MODE_STREAM)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            trackBuilder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                        }
                        audioTrack = trackBuilder.build()
                        val playout = PlayoutGovernor(
                            audioTrack!!, sampleRate, frameSize, effectiveLatencyMs, TAG
                        )

                        val prerollLen = (sampleRate * frameSize * 30 / 1000)
                            .coerceIn(0, playbackBufferSize - frameSize)
                            .let { it - (it % frameSize) }
                        if (prerollLen > 0) {
                            audioTrack!!.write(ByteArray(prerollLen), 0, prerollLen, AudioTrack.WRITE_BLOCKING)
                            playout.noteWritten(prerollLen)
                        }
                        audioTrack!!.play()
                        LinkMetrics.start(
                            if (sessionUsesUsb()) "USB" else "WIFI",
                            sampleRate
                        )

                        connectionStatus.value = context.getString(R.string.status_contacting_server, serverInfo.ip)
                        // A session still open on that server from before is closed from its own port.
                        val owed = owedBye?.takeIf { it.ip == serverInfo.ip && it.port == serverInfo.port }
                        if (owed != null) {
                            owedBye = null
                            owedByeJob?.cancelAndJoin()
                            socket = runCatching {
                                aSocket(selectorManager).udp().bind(InetSocketAddress(NetAddr.wildcardFor(serverInfo.ip), owed.localPort)) { receiveBufferSize = 1 shl 20 }
                            }.getOrNull()
                        }
                        if (socket == null) {
                            socket = aSocket(selectorManager).udp().bind(InetSocketAddress(NetAddr.wildcardFor(serverInfo.ip), 0)) { receiveBufferSize = 1 shl 20 }
                        }
                        val sock = socket!!
                        val remoteAddress = InetSocketAddress(serverInfo.ip, serverInfo.port)
                        if (owed != null) runCatching {
                            sock.send(Datagram(buildPacket { writeText("CLIENT_BYE") }, remoteAddress))
                        }

                        val cnonce = WfasAuth.nonceHex()
                        var helloMsg = "${clientHelloMessage()};cnonce=$cnonce"
                        var proved = false
                        var clientSnonce = ""
                        var clientKey = renewal?.key ?: clientPresharedKey
                        var sessionEncrypted = false
                        runCatching { sock.send(Datagram(buildPacket { writeText(helloMsg) }, remoteAddress)) }
                            .onFailure {
                                // Still no network: the old session is still to be closed.
                                if (owed != null) oweBye(owed.ip, owed.port, owed.localPort)
                                if (renewal == null) throw it
                            }
                        connectionStatus.value = context.getString(R.string.status_waiting_for_ack)

                        var handshakeDeadline = renewal?.until ?: (System.currentTimeMillis() + 30000)
                        var handshakeOk = false

                        suspend fun promptKeyAndRestart(wrong: Boolean): Boolean {
                            // Nobody may be there while a lost session is taken up again.
                            if (renewal != null) return false
                            val k = requestKeyFromUi(wrong) ?: return false
                            if (k.isBlank()) return false
                            clientKey = k
                            proved = false
                            helloMsg = "${clientHelloMessage()};cnonce=$cnonce"
                            sock.send(Datagram(buildPacket { writeText(helloMsg) }, remoteAddress))
                            handshakeDeadline = System.currentTimeMillis() + 30000
                            return true
                        }

                        var helloWaitMs = 150L
                        var helloAttempts = 0
                        var anyReplyReceived = false
                        val handshakeStartedAt = System.currentTimeMillis()
                        while (System.currentTimeMillis() < handshakeDeadline) {
                            if (!anyReplyReceived && renewal == null &&
                                System.currentTimeMillis() - handshakeStartedAt >= SILENT_PEER_TIMEOUT_MS
                            ) {
                                AppLog.w(TAG, "[CLIENT] no answer after ${SILENT_PEER_TIMEOUT_MS}ms, giving up")
                                connectionStatus.value = context.getString(R.string.status_server_silent_maybe_outdated)
                                unresponsiveServer.value =
                                    serverInfo.hostname.ifBlank { serverInfo.ip }
                                isStreamingCurrent.value = false
                                withContext(Dispatchers.Main) { onServerDisconnected?.invoke() }
                                return@launch
                            }
                            val ackMsg = try {
                                withTimeout(helloWaitMs) { socket.receive() }.packet.readText().trim()
                            } catch (e: TimeoutCancellationException) {
                                helloAttempts++
                                helloWaitMs = (helloWaitMs * 2).coerceAtMost(2000L)
                                // The network may go away right now: the time limit decides.
                                runCatching { sock.send(Datagram(buildPacket { writeText(helloMsg) }, remoteAddress)) }
                                AppLog.d(TAG, "[CLIENT] no answer, resend #$helloAttempts, next wait ${helloWaitMs}ms")
                                continue
                            }
                            anyReplyReceived = true
                            when {
                                ackMsg.startsWith(NetworkSettings.INCOMPATIBLE_PREFIX) -> {
                                    signalProtocolMismatch(parseProtocolVersion(ackMsg), PeerRole.SENDER)
                                    connectionStatus.value = context.getString(R.string.status_protocol_incompatible)
                                    return@launch
                                }
                                ackMsg == NetworkSettings.BUSY_MESSAGE -> {
                                    AppLog.w(TAG, "[CLIENT] server busy with another device")
                                    connectionStatus.value = context.getString(R.string.status_server_busy)
                                    isStreamingCurrent.value = false
                                    withContext(Dispatchers.Main) { onServerDisconnected?.invoke() }
                                    return@launch
                                }
                                ackMsg == NetworkSettings.UNAUTHORIZED_MESSAGE -> {
                                    if (clientKeyFromInvite) {
                                        pendingInviteRejected.value = true
                                        connectionStatus.value = context.getString(R.string.status_unauthorized)
                                        isStreamingCurrent.value = false
                                        return@launch
                                    }
                                    if (!promptKeyAndRestart(true)) {
                                        connectionStatus.value = context.getString(R.string.status_unauthorized)
                                        return@launch
                                    }
                                }
                                ackMsg == NetworkSettings.PENDING_MESSAGE -> {
                                    connectionStatus.value = context.getString(R.string.status_awaiting_approval)
                                }
                                ackMsg.startsWith(NetworkSettings.AUTH_REQUIRED_PREFIX) -> {
                                    if (clientKey.isEmpty() && renewal != null) {
                                        connectionStatus.value = context.getString(R.string.status_unauthorized)
                                        return@launch
                                    }
                                    if (clientKey.isEmpty()) {
                                        val k = requestKeyFromUi(false)
                                        if (k.isNullOrBlank()) {
                                            connectionStatus.value = context.getString(R.string.status_key_required)
                                            return@launch
                                        }
                                        clientKey = k
                                        handshakeDeadline = System.currentTimeMillis() + 30000
                                    }
                                    val snonce = WfasAuth.getToken(ackMsg, "snonce") ?: ""
                                    clientSnonce = snonce
                                    val sproof = WfasAuth.getToken(ackMsg, "sproof") ?: ""
                                    if (!WfasAuth.constantTimeEquals(sproof, WfasAuth.proof(clientKey, 'S', cnonce, snonce))) {
                                        if (!promptKeyAndRestart(true)) {
                                            connectionStatus.value = context.getString(R.string.status_unauthorized)
                                            return@launch
                                        }
                                    } else {
                                        val cproof = WfasAuth.proof(clientKey, 'C', cnonce, snonce)
                                        helloMsg = "${clientHelloMessage()};cnonce=$cnonce;cproof=$cproof"
                                        proved = true
                                        sock.send(Datagram(buildPacket { writeText(helloMsg) }, remoteAddress))
                                    }
                                }
                                ackMsg.startsWith(NetworkSettings.HELLO_ACK_PREFIX) -> {
                                    val serverVersion = parseProtocolVersion(ackMsg)
                                    if (serverVersion != WFAS_PROTOCOL_VERSION) {
                                        signalProtocolMismatch(serverVersion, PeerRole.SENDER)
                                        connectionStatus.value = context.getString(R.string.status_protocol_incompatible)
                                        return@launch
                                    }
                                    if (clientKey.isNotEmpty() && !proved) {
                                        connectionStatus.value = context.getString(R.string.status_unauthorized)
                                        return@launch
                                    }
                                    if (WfasAuth.getToken(ackMsg, "enc") == "1") sessionEncrypted = true
                                    handshakeOk = true
                                }
                            }
                            if (handshakeOk) break
                        }
                        if (!handshakeOk && renewal != null) {
                            connectionStatus.value = context.getString(R.string.status_server_disconnected)
                            return@launch
                        }
                        if (!handshakeOk) {
                            throw Exception(context.getString(R.string.status_handshake_failed_unexpected_response, "timeout"))
                        }

                        val sessionKeys = if (clientKey.isNotEmpty() && proved)
                            WfasCrypto.deriveUnicast(clientKey, cnonce, clientSnonce) else null
                        val recvDir: WfasCrypto.Dir? = sessionKeys?.second
                        micSendDir = if (sessionEncrypted) sessionKeys?.first else null
                        sessionEncryptedLive.value = sessionEncrypted && recvDir != null
                        startMicOnce()
                        val recvWin = WfasCrypto.ReplayWindow()
                        var serverEncrypts = sessionEncrypted

                        connectionStatus.value = context.getString(R.string.status_streaming)
                        if (connectionSoundEnabled) playConnectionSound(context)
                        connectedSuccessfully = true

                        val link = LinkRecovery(System.currentTimeMillis(), recoveryWindowMs)
                        recovery = link
                        val homeAddress = LinkRecovery.localAddressTowards(serverInfo.ip)

                        val MAGIC_0: Byte = 0x57
                        val MAGIC_1: Byte = 0x46
                        val HEADER_SIZE = 10

                        var expectedSeq = -1
                        var lastGoodPcm: ByteArray? = null
                        var concealTail: ByteArray? = null
                        var inSilenceRun = false
                        var versionChecked = false

                        val watchdogJob = launch {
                            while (isActive) {
                                delay(1000)
                                when (link.tick(System.currentTimeMillis())) {
                                    LinkRecovery.Step.NONE -> {}
                                    LinkRecovery.Step.LOST -> {
                                        AppLog.w(TAG, "[CLIENT] no PING: waiting for the network")
                                        micPaused = true
                                        connectionStatus.value = context.getString(R.string.status_link_lost_waiting)
                                        if (disconnectionSoundEnabled) { playDisconnectionSound(context); disconnectionSoundPlayed = true }
                                    }
                                    LinkRecovery.Step.PROBE -> runCatching {
                                        sock.send(Datagram(buildPacket { writeText("MODE_PROBE") }, remoteAddress))
                                    }
                                    LinkRecovery.Step.GIVE_UP -> {
                                        AppLog.w(TAG, "[CLIENT] the server did not come back, disconnecting")
                                        connectionStatus.value = context.getString(R.string.status_server_disconnected)
                                        streamingJob?.cancel()
                                        break
                                    }
                                }
                            }
                        }

                        var packetMs = 0
                        var pendingSmooth = false
                        var silenceRunMs = 0
                        var silenceRunLogged = false

                        suspend fun playPacket(bytes: ByteArray, smooth: Boolean = false) {
                            if (bytes.size < HEADER_SIZE) return

                            if (!versionChecked) {
                                versionChecked = true
                                val packetVersion = bytes[2].toInt() and 0xFF
                                if (packetVersion != WFAS_PROTOCOL_VERSION) {
                                    signalProtocolMismatch(packetVersion, PeerRole.SENDER)
                                    connectionStatus.value = context.getString(R.string.status_protocol_incompatible)
                                    streamingJob?.cancel()
                                    return
                                }
                            }

                            val encFlag = (bytes[3].toInt() and WfasCrypto.FLAG_ENCRYPTED) != 0
                            val data: ByteArray
                            if (encFlag) {
                                if (recvDir == null) return
                                val r = WfasCrypto.decryptPacket(recvDir, recvWin, bytes, bytes.size)
                                if (r !is WfasCrypto.Decrypted.Ok) return
                                serverEncrypts = true
                                data = ByteArray(HEADER_SIZE + r.pcm.size)
                                System.arraycopy(bytes, 0, data, 0, HEADER_SIZE)
                                System.arraycopy(r.pcm, 0, data, HEADER_SIZE, r.pcm.size)
                            } else {
                                if (serverEncrypts) return
                                data = bytes
                            }

                            val flags     = data[3].toInt() and 0xFF
                            val seq       = ((data[4].toInt() and 0xFF) shl 8) or (data[5].toInt() and 0xFF)
                            val isSilence = (flags and 0x01) != 0

                            LinkMetrics.onPacket(
                                seq,
                                ((data[6].toLong() and 0xFF) shl 24) or
                                        ((data[7].toLong() and 0xFF) shl 16) or
                                        ((data[8].toLong() and 0xFF) shl 8) or
                                        (data[9].toLong() and 0xFF)
                            )

                            if (expectedSeq == -1) {
                                expectedSeq = seq
                            } else {
                                val gap = (seq - expectedSeq) and 0xFFFF
                                if (gap in 1..8 && !playout.shouldDrop(lastGoodPcm?.size ?: 0)) {
                                    val ref = lastGoodPcm
                                    if (ref != null && frameSize > 0) {
                                        val wanted = gap.coerceAtMost(3) * ref.size
                                        val filled = rampedConceal(ref, wanted, frameSize)
                                        if (filled != null) {
                                            val body = wanted - (wanted % frameSize)
                                            audioTrack.write(filled, 0, body, AudioTrack.WRITE_BLOCKING)
                                            playout.noteWritten(body)
                                            concealTail = filled.copyOfRange(body, filled.size)
                                        }
                                    }
                                }
                            }

                            expectedSeq = (seq + 1) and 0xFFFF

                            if (isSilence || data.size <= HEADER_SIZE) {
                                val silenceLen = lastGoodPcm?.size ?: 3840
                                silenceRunMs += packetMs
                                if (silenceRunMs > 10_000 && !silenceRunLogged) {
                                    silenceRunLogged = true
                                    AppLog.w(TAG, "[CLIENT] the server has been sending silence-flagged packets for over 10s: " +
                                            "the stream is alive but the capture side has nothing to send")
                                }
                                if (playout.shouldDrop(silenceLen)) {
                                    pendingSmooth = true
                                } else {
                                    val ref = lastGoodPcm
                                    val fadeOut = if (!inSilenceRun && ref != null && frameSize > 0)
                                        rampedConceal(ref, silenceLen, frameSize) else null
                                    if (fadeOut != null) {
                                        val body = silenceLen - (silenceLen % frameSize)
                                        audioTrack.write(fadeOut, 0, body, AudioTrack.WRITE_BLOCKING)
                                        playout.noteWritten(body)
                                        concealTail = fadeOut.copyOfRange(body, fadeOut.size)
                                    } else {
                                        concealTail = null
                                        val silenceBuffer = ByteArray(silenceLen)
                                        audioTrack.write(silenceBuffer, 0, silenceLen, AudioTrack.WRITE_BLOCKING)
                                        playout.noteWritten(silenceLen)
                                    }
                                }
                                inSilenceRun = true
                            } else {
                                inSilenceRun = false
                                silenceRunMs = 0
                                silenceRunLogged = false
                                val pcmLen = data.size - HEADER_SIZE
                                if (frameSize > 0 && sampleRate > 0) {
                                    packetMs = (pcmLen * 1000) / (sampleRate * frameSize)
                                }
                                if (playout.shouldDrop(pcmLen)) {
                                    pendingSmooth = true
                                    if (lastGoodPcm == null || lastGoodPcm!!.size != pcmLen) {
                                        lastGoodPcm = ByteArray(pcmLen)
                                    }
                                    data.copyInto(lastGoodPcm!!, 0, HEADER_SIZE, HEADER_SIZE + pcmLen)
                                    return
                                }
                                val plcTail = concealTail
                                concealTail = null
                                if (plcTail != null && frameSize > 0 && pcmLen >= frameSize) {
                                    pendingSmooth = false
                                    val merged = crossfadeIntoReal(data, HEADER_SIZE, pcmLen, plcTail, frameSize)
                                    denoiseInPlace(merged, 0, pcmLen)
                                    audioTrack.write(merged, 0, pcmLen, AudioTrack.WRITE_BLOCKING)
                                    playout.noteWritten(pcmLen)
                                    com.cuscus.wifiaudiostreaming.dsp.AmbientSpectrumAnalyzer
                                        .feedFrame(merged, 0, pcmLen, frameSize / 2, sampleRate)
                                    if (lastGoodPcm == null || lastGoodPcm!!.size != pcmLen) {
                                        lastGoodPcm = ByteArray(pcmLen)
                                    }
                                    data.copyInto(lastGoodPcm!!, 0, HEADER_SIZE, HEADER_SIZE + pcmLen)
                                    return
                                }
                                val fadeIn = smooth || pendingSmooth
                                pendingSmooth = false
                                val ref = lastGoodPcm
                                if (fadeIn && ref != null && ref.size >= 2 && pcmLen >= 2) {
                                    val outBuf = ByteArray(pcmLen)
                                    System.arraycopy(data, HEADER_SIZE, outBuf, 0, pcmLen)
                                    val fadeSamples = (minOf(ref.size, pcmLen) / 2).coerceAtMost(256)
                                    val refBuf = ByteBuffer.wrap(ref).order(ByteOrder.LITTLE_ENDIAN)
                                    val outB   = ByteBuffer.wrap(outBuf).order(ByteOrder.LITTLE_ENDIAN)
                                    for (s in 0 until fadeSamples) {
                                        val t = (s + 1).toFloat() / (fadeSamples + 1)
                                        val refS = refBuf.getShort(s * 2).toInt()
                                        val newS = outB.getShort(s * 2).toInt()
                                        val mixed = (refS * (1f - t) + newS * t).toInt()
                                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                        outB.putShort(s * 2, mixed.toShort())
                                    }
                                    denoiseInPlace(outBuf, 0, pcmLen)
                                    audioTrack.write(outBuf, 0, pcmLen, AudioTrack.WRITE_BLOCKING)
                                    playout.noteWritten(pcmLen)
                                    // Feed ambient spectrum visualizer (client side – crossfade branch)
                                    com.cuscus.wifiaudiostreaming.dsp.AmbientSpectrumAnalyzer
                                        .feedFrame(outBuf, 0, pcmLen, frameSize / 2, sampleRate)
                                } else {
                                    denoiseInPlace(data, HEADER_SIZE, pcmLen)
                                    audioTrack.write(data, HEADER_SIZE, pcmLen, AudioTrack.WRITE_BLOCKING)
                                    playout.noteWritten(pcmLen)
                                    // Feed ambient spectrum visualizer (client side – normal branch)
                                    com.cuscus.wifiaudiostreaming.dsp.AmbientSpectrumAnalyzer
                                        .feedFrame(data, HEADER_SIZE, pcmLen, frameSize / 2, sampleRate)
                                }
                                if (lastGoodPcm == null || lastGoodPcm!!.size != pcmLen) {
                                    lastGoodPcm = ByteArray(pcmLen)
                                }
                                data.copyInto(lastGoodPcm!!, 0, HEADER_SIZE, HEADER_SIZE + pcmLen)
                            }
                        }

                        try {
                            while (isActive) {
                                val audio = ArrayList<ByteArray>()
                                var byeReceived = false
                                var dg: Datagram? = socket.receive()
                                while (dg != null) {
                                    val pk = dg.packet
                                    val pb = ByteArray(pk.remaining.toInt())
                                    pk.readFully(pb)
                                    if (pb.size >= 2 && pb[0] == MAGIC_0 && pb[1] == MAGIC_1) {
                                        audio.add(pb)
                                    } else {
                                        val ctrl = pb.toString(Charsets.UTF_8).trim()
                                        when (ctrl) {
                                            "PING" -> if (link.heard(System.currentTimeMillis())) {
                                                AppLog.i(TAG, "[CLIENT] the network is back, the session goes on")
                                                // After a long gap the next packet is a new beginning.
                                                expectedSeq = -1
                                                lastGoodPcm = null
                                                concealTail = null
                                                // Without a key, only towards the same network as before.
                                                micPaused = micSendDir == null &&
                                                    LinkRecovery.localAddressTowards(serverInfo.ip) != homeAddress
                                                connectionStatus.value = context.getString(R.string.status_streaming)
                                                disconnectionSoundPlayed = false
                                                if (connectionSoundEnabled) playConnectionSound(context)
                                            }
                                            // The server is there but ended the session: say hello again.
                                            // Without a key, only on the same network as before: elsewhere
                                            // it may be a stranger, and the user decides.
                                            "UNICAST" -> if (link.lost) {
                                                if (clientKey.isNotEmpty() || LinkRecovery.localAddressTowards(serverInfo.ip) == homeAddress) {
                                                    renew = Renewal(clientKey, link.deadline)
                                                } else {
                                                    connectionStatus.value = context.getString(R.string.status_server_disconnected)
                                                    byeReceived = true
                                                }
                                            }
                                            "BYE" -> {
                                                if (disconnectionSoundEnabled) { playDisconnectionSound(context); disconnectionSoundPlayed = true }
                                                byeReceived = true
                                            }
                                        }
                                    }
                                    dg = socket.incoming.tryReceive().getOrNull()
                                }
                                if (byeReceived) { streamingJob?.cancel(); break }
                                if (renew != null) break
                                if (audio.isEmpty()) continue

                                // Un burst grosso non significa latenza alta: quanto scartare
                                // lo decide PlayoutGovernor sulla coda reale di AudioTrack.
                                for (a in audio) {
                                    if (!isActive) break
                                    playPacket(a)
                                }
                                if (playout.hardResyncIfNeeded()) {
                                    expectedSeq = -1
                                    pendingSmooth = true
                                }
                                playout.retune()
                            }
                        } finally {
                            watchdogJob.cancel()
                        }
                    } finally {
                        LinkMetrics.stop()
                        // stop() throws on a track that never played: the rest must run anyway.
                        runCatching { audioTrack?.stop() }
                        audioTrack?.release()
                        // Reset ambient visualizer so the background fades cleanly
                        com.cuscus.wifiaudiostreaming.dsp.AmbientSpectrumAnalyzer.reset()
                        val localPort = runCatching { (socket?.localAddress as? InetSocketAddress)?.port }.getOrNull()
                        if (connectedSuccessfully && renew == null) {
                            withContext(NonCancellable) {
                                try {
                                    socket?.send(Datagram(buildPacket { writeText("CLIENT_BYE") }, InetSocketAddress(serverInfo.ip, serverInfo.port)))
                                } catch (_: Exception) {}
                            }
                        }
                        socket?.close()
                        runCatching { selectorManager.close() }
                        if (recovery?.lost == true && renew == null && localPort != null) {
                            oweBye(serverInfo.ip, serverInfo.port, localPort)
                        }
                    }
                } else {
                    var audioTrack: AudioTrack? = null
                    var multicastSocket: MulticastSocket? = null
                    val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    val multicastLock = wifiManager.createMulticastLock("wifi_audio_streaming_multicast_lock")
                    try {
                        multicastLock.acquire()
                        connectionStatus.value = context.getString(R.string.status_joining_multicast)
                        fun openGroup() = MulticastSocket(null).applyOrClose {
                            reuseAddress = true
                            bind(java.net.InetSocketAddress(serverInfo.port))
                            runCatching { receiveBufferSize = 128 * 1024 }
                            getWifiNetworkInterface(networkInterfaceName)?.let { networkInterface = it }
                            MulticastNet.joinAllGroups(this)
                            soTimeout = 2000
                        }
                        multicastSocket = openGroup()

                        val channelConfigOut = if (channelConfig == "STEREO") AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
                        val minBuffer = AudioTrack.getMinBufferSize(sampleRate, channelConfigOut, AudioFormat.ENCODING_PCM_16BIT)
                        prepareNoiseReducer(context, sampleRate, if (channelConfig == "STEREO") 2 else 1)
                        // Ultima rete: il dispositivo puo' rifiutare una combinazione
                        // che sulla carta e' valida. Meglio non riprodurre nulla.
                        if (minBuffer == AudioTrack.ERROR || minBuffer == AudioTrack.ERROR_BAD_VALUE) {
                            AppLog.e(TAG, "[CLIENT] AudioTrack does not support ${sampleRate}Hz/$channelConfig")
                            connectionStatus.value = context.getString(
                                R.string.status_unsupported_format,
                                "$sampleRate Hz, " + (if (channelConfig == "STEREO") "stereo" else "mono") + ", 16 bit"
                            )
                            isStreamingCurrent.value = false
                            withContext(Dispatchers.Main) { onServerDisconnected?.invoke() }
                            return@launch
                        }
                        val mcLatencyMs = UsbLink.effectiveLatencyMs(
                            SettingsDataStore(context).settingsFlow.first().latencyMs
                        )
                        val frameSize = if (channelConfig == "STEREO") 4 else 2
                        var playbackBufferSize = minBuffer.coerceAtLeast(
                            (mcLatencyMs + 200) * sampleRate / 1000 * frameSize
                        )

                        if (playbackBufferSize % frameSize != 0) {
                            playbackBufferSize += frameSize - (playbackBufferSize % frameSize)
                        }

                        audioTrack = AudioTrack.Builder()
                            .setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                    .build()
                            )
                            .setAudioFormat(
                                AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(sampleRate)
                                    .setChannelMask(channelConfigOut)
                                    .build()
                            )
                            .setBufferSizeInBytes(playbackBufferSize)
                            .setTransferMode(AudioTrack.MODE_STREAM)
                            .build()

                        val mcPlayout = PlayoutGovernor(
                            audioTrack, sampleRate, frameSize, mcLatencyMs, TAG
                        )
                        audioTrack.play()
                        LinkMetrics.start(if (sessionUsesUsb()) "USB" else "WIFI", sampleRate)
                        connectionStatus.value = context.getString(R.string.status_streaming)
                        if (connectionSoundEnabled) playConnectionSound(context)
                        connectedSuccessfully = true

                        val buffer = ByteArray(65536)
                        val packet = DatagramPacket(buffer, buffer.size)

                        val MC_MAGIC_0: Byte = 0x57
                        val MC_MAGIC_1: Byte = 0x46
                        val MC_HEADER_SIZE = 10
                        var mcVersionChecked = false
                        var mcDir: WfasCrypto.Dir? = null
                        var mcWin = WfasCrypto.ReplayWindow()
                        var mcExpectedSeq = -1
                        var mcLastGoodPcm: ByteArray? = null
                        var mcConcealTail: ByteArray? = null
                        var mcInSilence = false
                        val mcFrameSize = if (channelConfig == "STEREO") 4 else 2
                        var mcKey = clientPresharedKey
                        var mcKeyAsked = false
                        val mcExpectedEpoch = expectedMcastEpoch
                        val mcFromInvite = clientKeyFromInvite
                        // Whether the group is encrypted is settled here, from our
                        // own configuration (key set, invite, expected epoch) or
                        // from a beacon whose MAC verified - neither of which can be
                        // forged. Once settled, audio without FLAG_ENCRYPTED is not
                        // from the server and is dropped: the flag rides in the
                        // cleartext header, so it is never evidence on its own, and
                        // the sender does not get a per-packet vote on whether the
                        // AEAD applies.
                        var mcEncRequired = mcKey.isNotEmpty() || mcFromInvite || mcExpectedEpoch != null
                        var mcLastEpoch = when {
                            mcExpectedEpoch != null -> mcExpectedEpoch - 1
                            mcFromInvite -> 0L
                            else -> SettingsDataStore(context).getMcastClientEpoch(serverInfo.ip)
                        }
                        var mcEpochVerified = mcExpectedEpoch == null
                        var mcEpochRejected = false
                        var mcKeyRejected = false
                        var mcBeaconSeenAt = 0L
                        var mcMacFailStreak = 0
                        val beaconPrefixLen = WfasCrypto.MSG_MCAST_ENC.length
                        var mcLastRxAt = System.currentTimeMillis()
                        var mcAnyRx = false
                        var mcLostAt = 0L
                        var mcJoinedAt = mcLastRxAt

                        while (isActive) {
                            try {
                                packet.length = buffer.size
                                multicastSocket!!.receive(packet)
                                mcLastRxAt = System.currentTimeMillis()
                                mcAnyRx = true
                                if (mcLostAt != 0L) {
                                    mcLostAt = 0L
                                    micPaused = false
                                    mcExpectedSeq = -1
                                    mcLastGoodPcm = null
                                    mcConcealTail = null
                                    connectionStatus.value = context.getString(R.string.status_streaming)
                                    disconnectionSoundPlayed = false
                                    if (connectionSoundEnabled) playConnectionSound(context)
                                }
                                if (!streamLocks.held) streamLocks.hold()
                            } catch (_: java.net.SocketTimeoutException) {
                                if (System.currentTimeMillis() - mcLastRxAt >= MULTICAST_IDLE_LOCKS_MS) streamLocks.release()
                                val beaconExpected = mcDir != null || (mcKey.isNotEmpty() && !mcAnyRx)
                                val now = System.currentTimeMillis()
                                if (beaconExpected && now - mcLastRxAt >= MULTICAST_SILENCE_TIMEOUT_MS) {
                                    if (mcLostAt == 0L) {
                                        // Never heard at all, or no wait wanted: as before, it is over.
                                        val wait = mcAnyRx && recoveryWindowMs > 0
                                        connectionStatus.value = context.getString(
                                            if (wait) R.string.status_link_lost_waiting else R.string.status_server_disconnected
                                        )
                                        if (disconnectionSoundEnabled) {
                                            playDisconnectionSound(context)
                                            disconnectionSoundPlayed = true
                                        }
                                        if (!wait) break
                                        mcLostAt = now
                                        micPaused = true
                                    } else if (now - mcLostAt >= recoveryWindowMs) {
                                        connectionStatus.value = context.getString(R.string.status_server_disconnected)
                                        break
                                    }
                                }
                                // A network that went away takes the groups with it: join them again.
                                if (now - maxOf(mcLastRxAt, mcJoinedAt) >= LinkRecovery.GROUP_SILENCE_MS) {
                                    mcJoinedAt = now
                                    runCatching { openGroup() }.onSuccess { fresh ->
                                        val old = multicastSocket
                                        multicastSocket = fresh
                                        runCatching { old?.close() }
                                    }
                                }
                                continue
                            }

                            val audioPackets = ArrayList<ByteArray>()
                            var stopLoop = false
                            var mcAbort = false

                            suspend fun classify(src: ByteArray, plen: Int) {
                                if (plen <= 0) return
                                if (plen >= beaconPrefixLen &&
                                    String(src, 0, beaconPrefixLen, Charsets.US_ASCII) == WfasCrypto.MSG_MCAST_ENC) {
                                    if (mcBeaconSeenAt == 0L) mcBeaconSeenAt = System.currentTimeMillis()
                                    if (mcKey.isEmpty() && !mcKeyAsked) {
                                        mcKeyAsked = true
                                        mcKey = requestKeyFromUi(false) ?: ""
                                        if (mcKey.isBlank()) connectionStatus.value = context.getString(R.string.status_key_required)
                                        else mcEncRequired = true
                                    }
                                    if (mcKey.isNotEmpty()) {
                                        val info = WfasCrypto.parseMcastBeacon(mcKey, String(src, 0, plen, Charsets.US_ASCII), -1L)
                                        if (info != null && !mcEpochVerified) {
                                            mcEpochVerified = true
                                            if (mcExpectedEpoch != null && info.epoch != mcExpectedEpoch) {
                                                pendingEpochMismatch.value = true
                                            }
                                        }
                                        if (info == null) {
                                            mcMacFailStreak++
                                            if (mcDir != null && mcMacFailStreak >= 6) {
                                                pendingEpochMismatch.value = true
                                                connectionStatus.value =
                                                    context.getString(R.string.status_group_rekeyed)
                                                stopLoop = true
                                                return
                                            }
                                            if (mcDir == null && mcMacFailStreak >= 6 && !mcKeyRejected) {
                                                mcKeyRejected = true
                                                connectionStatus.value =
                                                    context.getString(R.string.key_dialog_wrong)
                                                if (mcFromInvite) {
                                                    pendingInviteRejected.value = true
                                                } else {
                                                    mcKey = ""
                                                    mcKeyAsked = false
                                                    mcMacFailStreak = 0
                                                    mcKeyRejected = false
                                                }
                                            }
                                        } else {
                                            mcMacFailStreak = 0
                                        }
                                        if (info != null && (info.epoch > mcLastEpoch || (mcDir == null && info.epoch == mcLastEpoch))) {
                                            mcDir = WfasCrypto.deriveMulticast(mcKey, info.salt)
                                            sessionEncryptedLive.value = true
                                            mcEncRequired = true
                                            mcWin = WfasCrypto.ReplayWindow()
                                            if (info.epoch > mcLastEpoch) {
                                                mcLastEpoch = info.epoch
                                                if (!mcFromInvite) {
                                                    SettingsDataStore(context).setMcastClientEpoch(serverInfo.ip, info.epoch)
                                                }
                                            }
                                        } else if (info != null && mcDir == null && !mcEpochRejected) {
                                            mcEpochRejected = true
                                            pendingEpochMismatch.value = true
                                            connectionStatus.value =
                                                context.getString(R.string.status_group_rekeyed)
                                        }
                                        if (info == null && !mcEpochVerified && mcExpectedEpoch != null &&
                                            System.currentTimeMillis() - mcBeaconSeenAt > 6000L
                                        ) {
                                            mcEpochVerified = true
                                            pendingEpochMismatch.value = true
                                        }
                                    }
                                    return
                                }
                                if (plen == 3 && String(src, 0, 3, Charsets.UTF_8) == "BYE") {
                                    connectionStatus.value =
                                        context.getString(R.string.status_server_disconnected)
                                    if (disconnectionSoundEnabled) { playDisconnectionSound(context); disconnectionSoundPlayed = true }
                                    stopLoop = true
                                    return
                                }
                                // Only WFAS packets are queued. Our sender always
                                // writes the header, encrypted or not, so a datagram
                                // without the magic is foreign traffic and never
                                // something to play: the desktop and the C reference
                                // (WFAS_PKT_OTHER) have always dropped it.
                                if (plen < MC_HEADER_SIZE || src[0] != MC_MAGIC_0 || src[1] != MC_MAGIC_1) return
                                audioPackets.add(src.copyOf(plen))
                            }

                            fun mcConcealBeforeSeq(seq: Int) {
                                if (mcExpectedSeq >= 0) {
                                    val gap = (seq - mcExpectedSeq) and 0xFFFF
                                    val ref = mcLastGoodPcm
                                    if (gap in 1..8 && ref != null) {
                                        val wanted = gap.coerceAtMost(3) * ref.size
                                        val filled = rampedConceal(ref, wanted, mcFrameSize)
                                        if (filled != null && !mcPlayout.shouldDrop(wanted)) {
                                            val body = wanted - (wanted % mcFrameSize)
                                            audioTrack.write(filled, 0, body, AudioTrack.WRITE_BLOCKING)
                                            mcPlayout.noteWritten(body)
                                            mcConcealTail = filled.copyOfRange(body, filled.size)
                                        }
                                    }
                                }
                                mcExpectedSeq = (seq + 1) and 0xFFFF
                            }

                            fun mcRemember(src: ByteArray, off: Int, lenBytes: Int) {
                                if (lenBytes <= 0) return
                                var keep = mcLastGoodPcm
                                if (keep == null || keep.size != lenBytes) {
                                    keep = ByteArray(lenBytes)
                                    mcLastGoodPcm = keep
                                }
                                System.arraycopy(src, off, keep, 0, lenBytes)
                                mcInSilence = false
                            }

                            fun mcFadeOutOnce() {
                                if (mcInSilence) return
                                mcInSilence = true
                                val ref = mcLastGoodPcm ?: return
                                val faded = rampedConceal(ref, ref.size, mcFrameSize) ?: return
                                if (mcPlayout.shouldDrop(ref.size)) return
                                val body = ref.size - (ref.size % mcFrameSize)
                                audioTrack.write(faded, 0, body, AudioTrack.WRITE_BLOCKING)
                                mcPlayout.noteWritten(body)
                                mcConcealTail = faded.copyOfRange(body, faded.size)
                            }

                            suspend fun playMc(audio: ByteArray) {
                                val len = audio.size
                                if (len >= MC_HEADER_SIZE && audio[0] == MC_MAGIC_0 && audio[1] == MC_MAGIC_1) {
                                    val mcSeq = ((audio[4].toInt() and 0xFF) shl 8) or (audio[5].toInt() and 0xFF)
                                    if (len == MC_HEADER_SIZE) {
                                        mcConcealBeforeSeq(mcSeq)
                                        mcFadeOutOnce()
                                        return
                                    }
                                    mcConcealBeforeSeq(mcSeq)
                                    LinkMetrics.onPacket(
                                        ((audio[4].toInt() and 0xFF) shl 8) or (audio[5].toInt() and 0xFF),
                                        ((audio[6].toLong() and 0xFF) shl 24) or
                                                ((audio[7].toLong() and 0xFF) shl 16) or
                                                ((audio[8].toLong() and 0xFF) shl 8) or
                                                (audio[9].toLong() and 0xFF)
                                    )
                                    if (!mcVersionChecked) {
                                        mcVersionChecked = true
                                        val packetVersion = audio[2].toInt() and 0xFF
                                        if (packetVersion != WFAS_PROTOCOL_VERSION) {
                                            signalProtocolMismatch(packetVersion, PeerRole.SENDER)
                                            connectionStatus.value = context.getString(R.string.status_protocol_incompatible)
                                            mcAbort = true
                                            return
                                        }
                                    }
                                    if ((audio[3].toInt() and WfasCrypto.FLAG_ENCRYPTED) != 0) {
                                        val dir = mcDir
                                        if (dir != null) {
                                            val r = WfasCrypto.decryptPacket(dir, mcWin, audio, len)
                                            if (r is WfasCrypto.Decrypted.Ok && r.pcm.isNotEmpty()) {
                                                startMicOnce(encryptedMulticast = true)
                                                if (mcPlayout.shouldDrop(r.pcm.size)) return
                                                val t = mcConcealTail
                                                mcConcealTail = null
                                                val outPcm = if (t != null && r.pcm.size >= mcFrameSize)
                                                    crossfadeIntoReal(r.pcm, 0, r.pcm.size, t, mcFrameSize) else r.pcm
                                                denoiseInPlace(outPcm, 0, outPcm.size)
                                                audioTrack.write(outPcm, 0, outPcm.size, AudioTrack.WRITE_BLOCKING)
                                                mcPlayout.noteWritten(outPcm.size)
                                                mcRemember(r.pcm, 0, r.pcm.size)
                                                // Feed ambient spectrum visualizer (multicast encrypted)
                                                com.cuscus.wifiaudiostreaming.dsp.AmbientSpectrumAnalyzer
                                                    .feedFrame(r.pcm, 0, r.pcm.size, if (channelConfig == "STEREO") 2 else 1, sampleRate)
                                            }
                                        }
                                    } else if (!mcEncRequired) {
                                        val pcmLen = len - MC_HEADER_SIZE
                                        if (pcmLen > 0) {
                                            startMicOnce()
                                            if (mcPlayout.shouldDrop(pcmLen)) return
                                            mcRemember(audio, MC_HEADER_SIZE, pcmLen)
                                            val t = mcConcealTail
                                            mcConcealTail = null
                                            val outPcm = if (t != null && pcmLen >= mcFrameSize)
                                                crossfadeIntoReal(audio, MC_HEADER_SIZE, pcmLen, t, mcFrameSize)
                                            else audio.copyOfRange(MC_HEADER_SIZE, MC_HEADER_SIZE + pcmLen)
                                            denoiseInPlace(outPcm, 0, pcmLen)
                                            audioTrack.write(outPcm, 0, pcmLen, AudioTrack.WRITE_BLOCKING)
                                            mcPlayout.noteWritten(pcmLen)
                                            // Feed ambient spectrum visualizer (multicast plain header)
                                            com.cuscus.wifiaudiostreaming.dsp.AmbientSpectrumAnalyzer
                                                .feedFrame(outPcm, 0, pcmLen, if (channelConfig == "STEREO") 2 else 1, sampleRate)
                                        }
                                    }
                                }
                                // No branch for datagrams without the magic:
                                // classify does not even queue them.
                            }

                            classify(packet.data, packet.length)

                            if (stopLoop) break
                            if (audioPackets.isEmpty()) continue

                            mcPlayout.hardResyncIfNeeded()
                            for (a in audioPackets) {
                                if (!isActive) break
                                playMc(a)
                            }
                            mcPlayout.retune()
                            if (mcAbort) break
                        }
                    } finally {
                        LinkMetrics.stop()
                        // stop() throws on a track that never played: the rest must run anyway.
                        runCatching { audioTrack?.stop() }
                        audioTrack?.release()
                        // Reset ambient visualizer so the background fades cleanly
                        com.cuscus.wifiaudiostreaming.dsp.AmbientSpectrumAnalyzer.reset()
                        try {
                            multicastSocket?.let { MulticastNet.leaveAllGroups(it) }
                        } catch (_: Exception) {}
                        multicastSocket?.close()
                        if (multicastLock.isHeld) multicastLock.release()
                    }
                }
            } catch (e: BindException) {
                connectionStatus.value = context.getString(R.string.status_port_in_use)
            } catch (e: Exception) {
                if (e is TimeoutCancellationException) {
                    connectionStatus.value = "Timeout connessione al server"
                } else if (e !is CancellationException) {
                    connectionStatus.value = context.getString(R.string.status_client_error, e.message)
                }
            } finally {
                streamLocks.release()
                micStreamingJob?.cancel()
                micStreamingJob = null
                isMicMuted.value = false
                val again = renew
                if (again == null && connectedSuccessfully && !disconnectionSoundPlayed && disconnectionSoundEnabled) {
                    playDisconnectionSound(context)
                }
                if (again != null) {
                    scope.launch(Dispatchers.Main) {
                        // The user may have stopped it, or started something else, meanwhile.
                        if (!isStreamingCurrent.value || streamGeneration != generation) return@launch
                        clientRecoveryWindowMs = recoveryWindowMs
                        startClient(
                            context, serverInfo, localSampleRate, localChannelConfig, bufferSize, sendMicrophone, micPort,
                            networkInterfaceName, connectionSoundEnabled, disconnectionSoundEnabled, again, onServerDisconnected
                        )
                    }
                } else if (isStreamingCurrent.value) {
                    scope.launch(Dispatchers.Main) {
                        val currentStatus = connectionStatus.value
                        stopStreaming(context)

                        val contactingPrefix = context.getString(R.string.status_contacting_server, "").substringBefore("%")
                        val waitingClientPrefix = context.getString(R.string.status_waiting_for_client, 0).substringBefore("%")
                        val joiningPrefix = context.getString(R.string.status_joining_multicast)
                        val waitingAckPrefix = context.getString(R.string.status_waiting_for_ack)

                        if (currentStatus != context.getString(R.string.status_idle) &&
                            currentStatus != context.getString(R.string.status_streaming) &&
                            !currentStatus.startsWith(contactingPrefix) &&
                            !currentStatus.startsWith(waitingClientPrefix) &&
                            !currentStatus.startsWith(joiningPrefix) &&
                            !currentStatus.startsWith(waitingAckPrefix)
                        ) {
                            connectionStatus.value = currentStatus
                        }
                        onServerDisconnected?.invoke()
                    }
                }
            }
        }
    }

    fun stopStreaming(context: Context) {
        activePeerIp = null
        unicastPeerConnected.value = false
        sessionEncryptedLive.value = false
        // Va letto prima dell'azzeramento: serve a sapere se eravamo noi il server.
        val wasServing = isServerStreaming
        isServerStreaming = false
        cancelDonationTimer()

        try { activeInternalRecord?.stop() } catch (_: Exception) {}
        try { activeMicRecord?.stop() } catch (_: Exception) {}

        streamingJob?.cancel()
        micStreamingJob?.cancel()
        rtpJob?.cancel()
        httpJob?.cancel()
        scope.launch { stopDlnaSession() }
        scope.launch { stopSnapcastSession() }

        try { activeInternalRecord?.release() } catch (_: Exception) {}
        activeInternalRecord = null

        try { activeMicRecord?.release() } catch (_: Exception) {}
        activeMicRecord = null

        streamingJob = null
        micStreamingJob = null
        rtpJob = null
        httpJob = null

        // Closed before the reference is dropped: cancelling the job does not
        // wake a blocking accept(), only closing the socket does. Dropped first,
        // the socket stayed open and the next start found the port taken.
        try { httpServerSocket?.close() } catch (_: Exception) {}
        httpServerSocket = null

        originalMediaVolume?.let {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0)
            originalMediaVolume = null
        }

        stopBroadcastingPresence()
        if (wasServing && !v3Serving) announceServerGone(context)
        // Off the main thread: ending a v3 session sends its goodbye.
        Wfas3Android.stopServerAsync()
        Wfas3Android.disconnectAsync()
        v3Serving = false

        connectionStatus.value = context.getString(R.string.status_idle)
        isStreamingCurrent.value = false
    }

    /** The running server is a WFAS v3 one: nothing of v2 is announced or withdrawn. */
    @Volatile private var v3Serving = false

    fun playConnectionSound(context: Context) {
        try {
            val player = android.media.MediaPlayer.create(context, R.raw.connection_sound)
            player?.setOnCompletionListener { it.release() }
            player?.start()
        } catch (_: Exception) {}
    }

    fun playDisconnectionSound(context: Context) {
        try {
            val player = android.media.MediaPlayer.create(context, R.raw.disconnection_sound)
            player?.setOnCompletionListener { it.release() }
            player?.start()
        } catch (_: Exception) {}
    }

    fun stopListeningForDevices() {
        listeningJob?.cancel()
        listeningJob = null
    }

    suspend fun restartListeningForDevices(context: Context, networkInterfaceName: String = "Auto") {
        val job = listeningJob
        listeningJob = null
        if (job != null) runCatching { job.cancelAndJoin() }
        discoveredDevices.value = emptyMap()
        startListeningForDevices(context, networkInterfaceName)
    }

    fun isListeningActive(): Boolean = listeningJob?.isActive == true

    fun stopAll() {
        stopBroadcastingPresence()
        stopListeningForDevices()
        scope.cancel()
    }

    private fun addADTStoPacket(packet: ByteArray, packetLen: Int, sampleRate: Int, channels: Int) {
        val profile = 2 // AAC LC
        val freqIdx = when (sampleRate) {
            96000 -> 0; 88200 -> 1; 64000 -> 2; 48000 -> 3; 44100 -> 4; 32000 -> 5;
            24000 -> 6; 22050 -> 7; 16000 -> 8; 12000 -> 9; 11025 -> 10; 8000 -> 11; else -> 3
        }
        packet[0] = 0xFF.toByte()
        packet[1] = 0xF9.toByte()
        packet[2] = (((profile - 1) shl 6) + (freqIdx shl 2) + (channels shr 2)).toByte()
        packet[3] = (((channels and 3) shl 6) + (packetLen shr 11)).toByte()
        packet[4] = ((packetLen and 0x7FF) shr 3).toByte()
        packet[5] = (((packetLen and 7) shl 5) + 0x1F).toByte()
        packet[6] = 0xFC.toByte()
    }

    fun getCurrentSsid(context: Context): String {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        val info = wifiManager.connectionInfo
        return info.ssid?.removePrefix("\"")?.removeSuffix("\"") ?: ""
    }

    suspend fun updateWidgetState(context: Context, isStreaming: Boolean, isServer: Boolean) {
        val manager = androidx.glance.appwidget.GlanceAppWidgetManager(context)

        // Aggiorna ServerWidget
        manager.getGlanceIds(ServerWidget::class.java).forEach { id ->
            updateAppWidgetState(context, id) { prefs ->
                prefs[WidgetKeys.IS_STREAMING] = isStreaming
                prefs[WidgetKeys.IS_SERVER] = isServer
            }
            ServerWidget().update(context, id)
        }

        // Aggiorna ClientWidget
        manager.getGlanceIds(ClientWidget::class.java).forEach { id ->
            updateAppWidgetState(context, id) { prefs ->
                prefs[WidgetKeys.IS_STREAMING] = isStreaming
                prefs[WidgetKeys.IS_SERVER] = isServer
            }
            ClientWidget().update(context, id)
        }
    }

    @SuppressLint("MissingPermission")
    private fun CoroutineScope.launchHttpSidecar(
        sampleRate: Int,
        channels: Int,
        port: Int
    ) = launch(Dispatchers.IO) {
        // USB mode is the cable only: the page is served on the cable address
        // alone, to callers on the cable, and not at all while it is not there.
        val cableOnly = UsbLink.cableOnly()
        val cableAddress = if (cableOnly) UsbLink.cableAddress() else null
        if (cableOnly && cableAddress == null) {
            AppLog.w(TAG, "HTTP server not started: USB mode keeps the audio on the cable, and the cable is not there")
            return@launch
        }
        var serverSocket: java.net.ServerSocket? = null
        try {
            // SO_REUSEADDR: connections of the previous session still in
            // TIME_WAIT must not keep the port from opening again.
            serverSocket = java.net.ServerSocket().applyOrClose {
                reuseAddress = true
                bind(if (cableAddress != null) java.net.InetSocketAddress(cableAddress, port) else java.net.InetSocketAddress(port))
            }
            httpServerSocket = serverSocket
            AppLog.d(TAG, "HTTP server started on port $port")

            // Anyone on the network can open this port, so what one caller can
            // hold is bounded: a handful of encoders (each /stream takes a
            // hardware codec), a cap on connections in flight, and a deadline
            // for the request line.
            val liveConnections = java.util.concurrent.atomic.AtomicInteger(0)
            val liveStreams = java.util.concurrent.atomic.AtomicInteger(0)
            while (isActive) {
                val client = serverSocket.accept()
                // Bound to the cable address, a caller from another network could
                // still reach it through this device's routing: only the cable is served.
                if (cableOnly && !UsbLink.isUsbPeer(client.inetAddress?.hostAddress)) {
                    runCatching { client.close() }
                    continue
                }
                if (liveConnections.incrementAndGet() > HTTP_MAX_CONNECTIONS) {
                    liveConnections.decrementAndGet()
                    runCatching { client.close() }
                    continue
                }
                launch(Dispatchers.IO) {
                    var streaming = false
                    var queue: java.util.concurrent.ArrayBlockingQueue<ByteArray>? = null
                    try {
                        client.soTimeout = HTTP_REQUEST_TIMEOUT_MS
                        val input = java.io.BufferedReader(java.io.InputStreamReader(client.inputStream))
                        val output = client.outputStream
                        val requestLine = input.readLine() ?: return@launch
                        var host: String? = null
                        var headerCount = 0
                        while (true) {
                            val line = input.readLine() ?: break
                            if (line.isEmpty()) break
                            if (++headerCount > HTTP_MAX_HEADERS) return@launch
                            if (line.startsWith("host:", ignoreCase = true)) host = line.substringAfter(':').trim()
                        }
                        client.soTimeout = 0
                        // A page on another domain that rebinds its DNS to this
                        // phone would be same-origin with the stream and could read
                        // it: only a Host that names this device locally is served.
                        if (!httpHostAllowed(host)) {
                            output.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            output.flush()
                            return@launch
                        }

                        if (requestLine.startsWith("GET /stream ")) {
                            if (liveStreams.incrementAndGet() > HTTP_MAX_STREAMS) {
                                liveStreams.decrementAndGet()
                                output.write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                                output.flush()
                                return@launch
                            }
                            streaming = true
                            // --- IL BROWSER VUOLE L'AUDIO ---
                            output.write("HTTP/1.1 200 OK\r\nContent-Type: audio/aac\r\nConnection: keep-alive\r\nCache-Control: no-cache\r\n\r\n".toByteArray())
                            output.flush()

                            val format = android.media.MediaFormat.createAudioFormat(android.media.MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                                setInteger(android.media.MediaFormat.KEY_AAC_PROFILE, android.media.MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                                setInteger(android.media.MediaFormat.KEY_BIT_RATE, 128000)
                                // FIX 2: Obblighiamo il chip ad accettare input giganti senza andare in overflow
                                setInteger(android.media.MediaFormat.KEY_MAX_INPUT_SIZE, 100000)
                            }

                            val codec = android.media.MediaCodec.createEncoderByType(android.media.MediaFormat.MIMETYPE_AUDIO_AAC)
                            codec.startOrRelease(format, android.media.MediaCodec.CONFIGURE_FLAG_ENCODE)

                            val bufferInfo = android.media.MediaCodec.BufferInfo()
                            val audio = httpListeners.open()
                            queue = audio
                            try {
                                while (isActive && !client.isClosed) {
                                    val pcmData = audio.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS)
                                    if (pcmData != null) {
                                        var offset = 0
                                        while (offset < pcmData.size && isActive && !client.isClosed) {
                                            val inputIndex = codec.dequeueInputBuffer(10000)
                                            if (inputIndex >= 0) {
                                                val inputBuffer = codec.getInputBuffer(inputIndex)
                                                inputBuffer?.clear()
                                                val capacity = inputBuffer?.capacity() ?: pcmData.size
                                                val chunk = minOf(pcmData.size - offset, capacity)
                                                inputBuffer?.put(pcmData, offset, chunk)
                                                codec.queueInputBuffer(inputIndex, 0, chunk, System.nanoTime() / 1000, 0)
                                                offset += chunk
                                            }
                                        }
                                    }

                                    var outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10000)
                                    while (outputIndex >= 0) {
                                        val outputBuffer = codec.getOutputBuffer(outputIndex)

                                        // --- FIX 1: IGNORA IL METADATO DI SISTEMA CHE FA CRASHARE IL BROWSER! ---
                                        if ((bufferInfo.flags and android.media.MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                            bufferInfo.size = 0
                                        }
                                        // ------------------------------------------------------------------------

                                        if (outputBuffer != null && bufferInfo.size > 0) {
                                            val outData = ByteArray(bufferInfo.size + 7)
                                            addADTStoPacket(outData, outData.size, sampleRate, channels)
                                            outputBuffer.position(bufferInfo.offset)
                                            outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                            outputBuffer.get(outData, 7, bufferInfo.size)

                                            output.write(outData)
                                            output.flush()
                                        }
                                        codec.releaseOutputBuffer(outputIndex, false)
                                        outputIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                                    }
                                }
                            } catch (e: Exception) {
                                AppLog.d(TAG, "HTTP client disconnected (broken pipe)")
                            } finally {
                                runCatching { codec.stop() }
                                runCatching { codec.release() }
                            }
                        } else {
                            // --- LA PAGINA WEB ---
                            val html = """
                                <!DOCTYPE html>
                                <html lang="en">
                                <head>
                                    <meta charset="UTF-8">
                                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                                    <title>WiFi Audio Streaming</title>
                                    <style>
                                        :root { --bg: #0f0f0f; --surface: #1e1e1e; --primary: #BB86FC; --text: #e0e0e0; --text-mut: #888; }
                                        body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; background: var(--bg); color: var(--text); display: flex; flex-direction: column; align-items: center; justify-content: center; min-height: 100vh; margin: 0; padding: 20px; box-sizing: border-box; }
                                        .card { background: var(--surface); padding: 32px; border-radius: 28px; box-shadow: 0 8px 32px rgba(0,0,0,0.5); text-align: center; max-width: 400px; width: 100%; border: 1px solid #2a2a2a; }
                                        .icon { font-size: 48px; margin-bottom: 12px; }
                                        h2 { margin: 0 0 8px 0; font-size: 22px; font-weight: 600; color: #fff; }
                                        p.subtitle { color: var(--text-mut); margin: 0 0 24px 0; font-size: 14px; }
                                        audio { width: 100%; border-radius: 50px; outline: none; display: none; }
                                        .play-btn { background: var(--primary); color: #000; border: none; padding: 16px 32px; border-radius: 50px; font-size: 16px; font-weight: bold; cursor: pointer; transition: transform 0.1s, opacity 0.2s; width: 100%; margin-bottom: 16px; }
                                        .play-btn:active { transform: scale(0.96); }
                                        .links { display: flex; flex-direction: column; gap: 10px; margin-top: 24px; }
                                        .links a { text-decoration: none; color: var(--text); background: rgba(255,255,255,0.05); padding: 14px; border-radius: 16px; font-size: 14px; transition: background 0.2s; border: 1px solid rgba(255,255,255,0.05); font-weight: 500; }
                                        .links a:hover { background: rgba(255,255,255,0.1); }
                                        .kofi { margin-top: 24px; padding-top: 20px; border-top: 1px solid rgba(255,255,255,0.05); }
                                        .kofi a { color: #FF5E5B; text-decoration: none; font-weight: bold; font-size: 15px; transition: opacity 0.2s; }
                                        .kofi a:hover { opacity: 0.8; }
                                    </style>
                                </head>
                                <body>
                                    <div class="card">
                                        <div class="icon">🎧</div>
                                        <h2>WiFi Audio Streaming</h2>
                                        <p class="subtitle">Codec AAC</p>
                                        
                                        <audio id="player" controls src="/stream"></audio>
                                        <button id="playBtn" class="play-btn" onclick="document.getElementById('player').style.display='block'; document.getElementById('player').play(); this.style.display='none';">▶ PLAY AUDIO</button>

                                        <div class="links">
                                            <a href="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop" target="_blank" rel="noopener noreferrer">💻 Get Desktop App (GitHub)</a>
                                            <a href="https://github.com/marcomorosi06/WiFiAudioStreaming-Android" target="_blank" rel="noopener noreferrer">📱 Get Android App (GitHub)</a>
                                            <a href="https://apt.izzysoft.de/fdroid/index/apk/com.cuscus.wifiaudiostreaming" target="_blank" rel="noopener noreferrer">📲 Get Android App (IzzyOnDroid)</a>
                                        </div>

                                        <div class="kofi">
                                            <a href="https://ko-fi.com/marcomorosi" target="_blank" rel="noopener noreferrer">☕ Support me on Ko-fi</a>
                                        </div>
                                    </div>
                                </body>
                                </html>
                            """.trimIndent()
                            val response = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=UTF-8\r\nContent-Length: ${html.toByteArray().size}\r\nConnection: close\r\n\r\n$html"
                            output.write(response.toByteArray())
                            output.flush()
                            client.close()
                        }
                    } catch (e: Exception) {
                        runCatching { client.close() }
                    } finally {
                        queue?.let { httpListeners.close(it) }
                        if (streaming) liveStreams.decrementAndGet()
                        liveConnections.decrementAndGet()
                        runCatching { client.close() }
                    }
                }
            }
        } catch (e: Exception) {
            if (e !is CancellationException) AppLog.w(TAG, "HTTP server error: ${e.message}")
        } finally {
            serverSocket?.close()
        }
    }
}