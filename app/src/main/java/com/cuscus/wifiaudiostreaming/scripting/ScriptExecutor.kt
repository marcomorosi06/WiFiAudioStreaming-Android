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

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import com.cuscus.wifiaudiostreaming.AudioCaptureService
import com.cuscus.wifiaudiostreaming.ClientService
import com.cuscus.wifiaudiostreaming.NetworkManager
import com.cuscus.wifiaudiostreaming.SecurityMode
import com.cuscus.wifiaudiostreaming.UsbLink
import com.cuscus.wifiaudiostreaming.WfasPolicy
import com.cuscus.wifiaudiostreaming.Wfas3Android
import com.cuscus.wifiaudiostreaming.ServerDelivery
import com.cuscus.wifiaudiostreaming.Wfas3Settings
import com.cuscus.wifiaudiostreaming.R
import com.cuscus.wifiaudiostreaming.ServerInfo
import com.cuscus.wifiaudiostreaming.NetAddr
import com.cuscus.wifiaudiostreaming.data.AppSettings
import com.cuscus.wifiaudiostreaming.data.SettingsDataStore
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

object ScriptExecutor {

    // I comandi possono pilotare il collegamento USB senza passare dalle
    // impostazioni: applicato prima di aprire qualsiasi socket, altrimenti
    // la scelta dell'interfaccia sarebbe gia' stata fatta.
    fun applyLinkOverrides(settings: AppSettings, command: ScriptCommand, context: Context) {
        val usb = command.bool(ScriptParams.USB) ?: settings.usbModeEnabled
        val latency = command.latency() ?: settings.usbLatencyMs
        UsbLink.configure(context.applicationContext, usb, latency)
        WfasPolicy.configure(resolveWfasMode(command) ?: settings.wfasMode)
        NetAddr.configureFamily(NetAddr.Family.fromKey(settings.ipFamily))
    }

    fun resolveWfasMode(command: ScriptCommand): String? = when (
        command.str(ScriptParams.WFASMODE)?.lowercase()?.replace("_", "-")
    ) {
        "always" -> WfasPolicy.MODE_ALWAYS
        "not-on-usb", "notonusb", "offonusb" -> WfasPolicy.MODE_OFF_ON_USB
        "off" -> WfasPolicy.MODE_OFF
        else -> null
    }

    suspend fun applyUsbAction(context: Context, command: ScriptCommand) {
        val store = SettingsDataStore(context.applicationContext)
        val settings = store.settingsFlow.first()
        val enable = command.bool(ScriptParams.USB) ?: !settings.usbModeEnabled
        store.saveUsbMode(enable)
        command.latency()?.let { store.saveUsbLatency(it) }
        resolveWfasMode(command)?.let { store.saveWfasMode(it) }
        UsbLink.configure(
            context.applicationContext,
            enable,
            command.latency() ?: settings.usbLatencyMs
        )
    }

    // Con usb=true e nessun IP il target e' il peer trovato sul cavo: il suo
    // indirizzo cambia a ogni sessione di tethering, quindi non si puo' fissare
    // in uno script.
    suspend fun resolveUsbPeer(timeoutMs: Long = 6000): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            NetworkManager.discoveredDevices.value.values
                .firstOrNull { it.viaUsb }?.let { return it.ip }
            kotlinx.coroutines.delay(300)
        }
        return null
    }

    private fun resolveAuthMode(command: ScriptCommand, fallback: String): String = when {
        command.str(ScriptParams.AUTHMODE) != null ->
            SecurityMode.storedMode(command.str(ScriptParams.AUTHMODE).orEmpty())
        command.str(ScriptParams.AUTHKEY) != null -> SecurityMode.KEY.name
        else -> fallback
    }

    suspend fun persistSecurityIfPresent(
        store: SettingsDataStore,
        current: AppSettings,
        command: ScriptCommand
    ) {
        val authMode = command.str(ScriptParams.AUTHMODE)
        val authKey = command.str(ScriptParams.AUTHKEY)
        if (authMode == null && authKey == null) return
        val resolvedKey = authKey ?: current.authKey
        store.saveSecurity(resolveAuthMode(command, current.securityMode), resolvedKey)
        store.saveQrPairing(false)
        if (authKey != null) store.saveManualAuthKey(resolvedKey)
    }

    fun resolveServerParams(settings: AppSettings, command: ScriptCommand): ResolvedServerParams {
        val rtpEnabled = command.bool(ScriptParams.RTP) ?: settings.rtpEnabled
        val httpEnabled = command.bool(ScriptParams.HTTP) ?: settings.httpEnabled
        val snapcastEnabled = command.bool(ScriptParams.SNAPCAST) ?: settings.snapcastEnabled
        // Only WFAS v2 needs its group path for the other protocols (ServerDelivery).
        val multicast = ServerDelivery.multicast(
            chosen = command.bool(ScriptParams.MULTICAST) ?: settings.lastMulticastMode,
            v3 = Wfas3Settings.isV3(settings),
            rtp = rtpEnabled, http = httpEnabled, dlna = settings.dlnaEnabled, snapcast = snapcastEnabled
        )
        return ResolvedServerParams(
            streamInternal = command.bool(ScriptParams.INTERNAL) ?: settings.streamInternal,
            streamMic = command.bool(ScriptParams.MIC) ?: settings.streamMic,
            sampleRate = command.sampleRate() ?: settings.sampleRate,
            channelConfig = command.channels() ?: settings.channelConfig,
            bufferSize = command.buffer() ?: settings.bufferSize,
            isMulticast = multicast,
            streamingPort = command.bindPort(ScriptParams.PORT) ?: settings.streamingPort,
            networkInterface = command.iface() ?: settings.networkInterface,
            rtpEnabled = rtpEnabled,
            rtpPort = command.bindPort(ScriptParams.RTPPORT) ?: settings.rtpPort,
            httpEnabled = httpEnabled,
            httpPort = command.bindPort(ScriptParams.HTTPPORT) ?: settings.httpPort,
            dlnaEnabled = settings.dlnaEnabled,
            dlnaPort = settings.dlnaPort,
            dlnaFormat = settings.dlnaFormat,
            dlnaDevices = settings.dlnaDevices,
            snapcastEnabled = snapcastEnabled,
            snapcastPort = command.bindPort(ScriptParams.SNAPCASTPORT) ?: settings.snapcastPort,
            snapcastControlPort = command.bindPort(ScriptParams.SNAPCASTCTRLPORT) ?: settings.snapcastControlPort,
            snapcastCodec = com.cuscus.wifiaudiostreaming.snapcast.SnapcastCodecs.normalize(
                command.str(ScriptParams.SNAPCASTCODEC) ?: settings.snapcastCodec
            ),
            snapcastChunkMs = settings.snapcastChunkMs,
            snapcastBufferMs = settings.snapcastBufferMs,
            snapcastStreamName = settings.snapcastStreamName,
            usbMode = command.bool(ScriptParams.USB) ?: settings.usbModeEnabled,
            usbLatencyMs = command.latency() ?: settings.usbLatencyMs,
            muteRender = settings.muteRender,
            serverPersist = settings.serverPersist
        )
    }

    /**
     * The same start with every protocol other than WFAS switched off. Those
     * protocols also force multicast, so the mode is resolved again from the
     * command and the settings instead of being copied from the full start.
     */
    fun resolveWfasOnlyParams(settings: AppSettings, command: ScriptCommand): ResolvedServerParams =
        resolveServerParams(
            settings.copy(
                rtpEnabled = false,
                httpEnabled = false,
                dlnaEnabled = false,
                snapcastEnabled = false
            ),
            command.copy(
                params = command.params + mapOf(
                    ScriptParams.RTP to "false",
                    ScriptParams.HTTP to "false",
                    ScriptParams.SNAPCAST to "false"
                )
            )
        )

    /** Display names of the protocols this start would serve without WFAS protection. */
    fun unprotectedProtocols(params: ResolvedServerParams): List<String> = buildList {
        if (params.rtpEnabled) add("RTP")
        if (params.httpEnabled) add("HTTP")
        if (params.dlnaEnabled) add("DLNA")
        if (params.snapcastEnabled) add("Snapcast")
    }

    fun startServerMicOnly(context: Context, params: ResolvedServerParams) {
        UsbLink.configure(context.applicationContext, params.usbMode, params.usbLatencyMs)
        val intent = Intent(context, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_START
            putExtra(AudioCaptureService.EXTRA_STREAM_INTERNAL, false)
            putExtra(AudioCaptureService.EXTRA_STREAM_MIC, true)
            putExtra("sample_rate", params.sampleRate)
            putExtra("channel_config", params.channelConfig)
            putExtra("buffer_size", params.bufferSize)
            putExtra(AudioCaptureService.EXTRA_IS_MULTICAST, params.isMulticast)
            putExtra("streaming_port", params.streamingPort)
            putExtra("network_interface", params.networkInterface)
            putExtra("rtp_enabled", params.rtpEnabled)
            putExtra("rtp_port", params.rtpPort)
            putExtra("http_enabled", params.httpEnabled)
            putExtra("http_port", params.httpPort)
            putExtra("dlna_enabled", params.dlnaEnabled)
            putExtra("dlna_port", params.dlnaPort)
            putExtra("dlna_format", params.dlnaFormat)
            putExtra("dlna_devices", params.dlnaDevices.toTypedArray())
            putExtra("snapcast_enabled", params.snapcastEnabled)
            putExtra("snapcast_port", params.snapcastPort)
            putExtra("snapcast_control_port", params.snapcastControlPort)
            putExtra("snapcast_codec", params.snapcastCodec)
            putExtra("snapcast_chunk_ms", params.snapcastChunkMs)
            putExtra("snapcast_buffer_ms", params.snapcastBufferMs)
            putExtra("snapcast_stream_name", params.snapcastStreamName)
            putExtra("mute_render", params.muteRender)
            putExtra("server_persist", params.serverPersist)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
        NetworkManager.isServerStreaming = true
        NetworkManager.isStreamingCurrent.value = true
    }

    fun stop(context: Context) {
        NetworkManager.stopStreaming(context)
        context.stopService(Intent(context, AudioCaptureService::class.java))
        context.stopService(Intent(context, ClientService::class.java))
        NetworkManager.isStreamingCurrent.value = false
    }

    /**
     * The v3 settings a server command asks for, for that start only
     * ([Wfas3Android.ServerOverride]). Nothing with WFAS v2.
     */
    fun applyV3ServerOverride(settings: AppSettings, command: ScriptCommand) {
        if (!Wfas3Settings.isV3(settings)) {
            Wfas3Android.clearServerOverride()
            return
        }
        Wfas3Android.setServerOverride(
            Wfas3Android.ServerOverride(
                codec = command.codec(),
                opusKbps = command.opusKbps(),
                opusFrame = command.opusFrame(),
                latencyMs = command.v3Latency(),
                sync = command.bool(ScriptParams.SYNC),
            )
        )
    }

    /**
     * Connects as a client. Runs with the app in front (MainActivity), on the
     * main thread: it may stop what is streaming and start a service.
     * [external]: the command came from outside the app, so refusals are
     * told with a notice rather than a toast.
     */
    @SuppressLint("MissingPermission")
    suspend fun connect(context: Context, command: ScriptCommand, external: Boolean = false) {
        val store = SettingsDataStore(context.applicationContext)
        val settings = store.settingsFlow.first()
        applyLinkOverrides(settings, command, context)
        val clientMic = command.bool(ScriptParams.CLIENTMIC) ?: settings.sendClientMicrophone

        if (Wfas3Settings.isV3(settings)) {
            connectV3(context, settings, command, clientMic, external)
            return
        }

        val wantsUsb = command.bool(ScriptParams.USB) == true
        // An address that is not an address is not a target: rejecting it here
        // keeps a malformed value from reaching the socket layer, and keeps a name
        // that would need resolving off a thread that must not block on DNS.
        val ip = command.address(ScriptParams.IP)
            ?: command.address(ScriptParams.CLIENTIP)
            ?: (if (wantsUsb) resolveUsbPeer() else null)
            ?: return
        val port = command.port(ScriptParams.PORT) ?: settings.streamingPort

        NetworkManager.connectionStatus.value = "Detecting mode for $ip..."
        val known = NetworkManager.discoveredDevices.value.values.find { it.ip == ip }
        val isMulti = known?.isMulticast ?: NetworkManager.probeIsMulticast(ip, port)
        val serverInfo = ServerInfo(ip = ip, isMulticast = isMulti, port = port)

        NetworkManager.clientPresharedKey = command.str(ScriptParams.AUTHKEY) ?: ""

        context.startService(Intent(context, ClientService::class.java))
        NetworkManager.isStreamingCurrent.value = true
        NetworkManager.startClient(
            context = context.applicationContext,
            serverInfo = serverInfo,
            sampleRate = command.sampleRate() ?: settings.sampleRate,
            channelConfig = command.channels() ?: settings.channelConfig,
            bufferSize = command.buffer() ?: settings.bufferSize,
            sendMicrophone = clientMic,
            micPort = command.bindPort(ScriptParams.MICPORT) ?: settings.micPort,
            networkInterfaceName = command.iface() ?: settings.networkInterface,
            connectionSoundEnabled = command.bool(ScriptParams.CONNSOUND) ?: settings.connectionSoundEnabled,
            disconnectionSoundEnabled = command.bool(ScriptParams.DISCSOUND) ?: settings.disconnectionSoundEnabled,
            onServerDisconnected = {
                NetworkManager.isStreamingCurrent.value = false
                context.stopService(Intent(context, ClientService::class.java))
            }
        )
    }

    /**
     * WFAS v3: the server is chosen by its pairing (see [V3Target]), never by
     * an address alone. With [ScriptParams.IP] the probes also go to that
     * address, which must be on the local network; the server answering there
     * must be the one named, when one is named. Without it the client looks
     * for the server by itself, as when connecting from the app, until it is
     * stopped.
     */
    private suspend fun connectV3(
        context: Context,
        settings: AppSettings,
        command: ScriptCommand,
        clientMic: Boolean,
        external: Boolean
    ) {
        val app = context.applicationContext
        fun refuse(text: String) = AutomationNotices.refused(app, text, external)

        val ipHint = command.address(ScriptParams.IP)
        if (ipHint != null && !NetAddr.isLocalScope(ipHint)) {
            refuse(app.getString(R.string.automation_v3_ip_not_local, NetAddr.display(ipHint)))
            return
        }

        val engineReady = withContext(Dispatchers.IO) { Wfas3Android.ensure(app, settings) != null }
        if (!engineReady) {
            refuse(Wfas3Android.failureText(app))
            return
        }
        Wfas3Android.refreshPairs()
        val target = V3Target.resolve(Wfas3Android.pairs.value, settings.v3LastPair, command.pairRef())
        val named = command.pairRef()?.takeIf { it != ScriptParams.PAIR_LAST }
        val found = when (target) {
            is V3Target.Found -> target
            V3Target.NoPairs -> return refuse(app.getString(R.string.automation_v3_no_pairs))
            V3Target.Choose -> {
                // No name and no "last": the address alone may still settle it.
                if (ipHint == null) return refuse(app.getString(R.string.automation_v3_choose))
                null
            }
            is V3Target.Unknown -> return refuse(app.getString(R.string.automation_v3_pair_unknown, target.name))
            is V3Target.Ambiguous -> return refuse(app.getString(R.string.automation_v3_pair_ambiguous, target.name))
            is V3Target.Suspect -> return refuse(app.getString(R.string.automation_v3_pair_suspect, target.name))
        }

        var slot = found?.slot ?: -1
        var at: com.cuscus.wifiaudiostreaming.wfas3.Wfas3Addr? = null
        if (ipHint != null) {
            NetworkManager.connectionStatus.value = app.getString(R.string.w3_manual_looking, NetAddr.display(ipHint))
            val hit = withContext(Dispatchers.IO) {
                val addr = runCatching { java.net.InetAddress.getByName(ipHint) }.getOrNull()
                if (addr == null) null
                else Wfas3Android.locate(app, 3000L, addr).entries.firstOrNull { it.value.sameHost(addr) }
            }
            if (hit == null) {
                refuse(app.getString(R.string.w3_script_v2_refused, NetAddr.display(ipHint)))
                return
            }
            // A name was given: the server at that address must be that one.
            if (named != null && found != null && hit.key != found.slot) {
                refuse(app.getString(R.string.automation_v3_pair_not_there, NetAddr.display(ipHint), found.name))
                return
            }
            slot = hit.key
            at = hit.value
        }
        if (slot < 0) return refuse(app.getString(R.string.automation_v3_choose))

        // The phone is a client from now on: what it was streaming stops first.
        if (NetworkManager.isStreamingCurrent.value || NetworkManager.isServerStreaming) stop(app)
        if (clientMic && ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            AutomationNotices.refused(app, app.getString(R.string.automation_mic_no_permission), external)
        }

        val clientIntent = Intent(app, ClientService::class.java)
        app.startService(clientIntent)
        val ok = withContext(Dispatchers.IO) {
            Wfas3Android.connect(app, settings.copy(sendClientMicrophone = clientMic), slot, at, clientMic)
        }
        if (!ok) {
            app.stopService(clientIntent)
            NetworkManager.connectionStatus.value = Wfas3Android.failureText(app)
        }
    }

    suspend fun applySet(context: Context, command: ScriptCommand) {
        val store = SettingsDataStore(context.applicationContext)
        val s = store.settingsFlow.first()

        val internal = command.bool(ScriptParams.INTERNAL)
        val mic = command.bool(ScriptParams.MIC)
        if (internal != null || mic != null) {
            store.saveAudioSourceSettings(internal ?: s.streamInternal, mic ?: s.streamMic)
        }

        val sampleRate = command.sampleRate()
        val channels = command.channels()
        if (sampleRate != null || channels != null) {
            store.saveAudioQualitySettings(sampleRate ?: s.sampleRate, channels ?: s.channelConfig)
        }

        command.buffer()?.let { store.saveBufferSize(it) }
        command.bindPort(ScriptParams.PORT)?.let { store.saveStreamingPort(it) }
        command.bindPort(ScriptParams.MICPORT)?.let { store.saveMicPort(it) }
        command.bool(ScriptParams.MULTICAST)?.let { store.saveLastMulticastMode(it) }

        val rtp = command.bool(ScriptParams.RTP)
        val rtpPort = command.bindPort(ScriptParams.RTPPORT)
        val http = command.bool(ScriptParams.HTTP)
        if (rtp != null || rtpPort != null || http != null) {
            store.saveServerProtocols(rtp ?: s.rtpEnabled, rtpPort ?: s.rtpPort, http ?: s.httpEnabled)
        }

        val httpPort = command.bindPort(ScriptParams.HTTPPORT)
        val httpSafari = command.bool(ScriptParams.HTTPSAFARI)
        if (httpPort != null || httpSafari != null) {
            store.saveHttpSettings(httpPort ?: s.httpPort, httpSafari ?: s.httpSafariMode)
        }

        // Only the shape of an interface name, or "Auto", is stored.
        command.iface()?.let { store.saveNetworkInterface(it) }
        command.address(ScriptParams.CLIENTIP)?.let { store.saveClientTileIp(it) }
        command.bool(ScriptParams.AUTOCONNECT)?.let { store.setAutoConnectEnabled(it) }
        command.bool(ScriptParams.CONNSOUND)?.let { store.saveConnectionSoundEnabled(it) }
        command.bool(ScriptParams.DISCSOUND)?.let { store.saveDisconnectionSoundEnabled(it) }

        command.bool(ScriptParams.USB)?.let { store.saveUsbMode(it) }
        command.latency()?.let { store.saveUsbLatency(it) }
        resolveWfasMode(command)?.let { store.saveWfasMode(it) }

        command.bool(ScriptParams.CLIENTMIC)?.let { store.saveSendClientMicrophone(it) }

        // WFAS v3 stream settings. Who may pair and whether pairing asks first
        // are kept as they are: they are never set from outside the app.
        val codec = command.codec()
        val kbps = command.opusKbps()
        val frame = command.opusFrame()
        val v3Latency = command.v3Latency()
        val sync = command.bool(ScriptParams.SYNC)
        if (codec != null || kbps != null || frame != null || v3Latency != null || sync != null) {
            store.saveV3Server(
                codec ?: s.v3Codec,
                kbps ?: s.v3OpusKbps,
                frame ?: s.v3OpusFrameSamples,
                v3Latency ?: s.v3LatencyMs,
                sync ?: s.v3Sync,
                s.v3AcceptNew,
                s.v3PairAsk
            )
        }

        // WFAS v2 only: a v3 command cannot carry a key (ScriptPolicy).
        persistSecurityIfPresent(store, s, command)
    }
}
