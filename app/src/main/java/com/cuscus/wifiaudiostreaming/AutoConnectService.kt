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

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.cuscus.wifiaudiostreaming.data.AutoConnectEntry
import com.cuscus.wifiaudiostreaming.data.SecretStore
import com.cuscus.wifiaudiostreaming.data.SettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException

class AutoConnectService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var isConnecting = false
    private var listenJob: Job? = null
    // The last entry reported as blocked by an unreadable network name, so the
    // notice is posted once rather than on every beacon.
    @Volatile private var lastSsidHintIp: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onCreate() {
        super.onCreate()
        NotificationCenter.ensureChannels(this)

        val notification = buildNotification(getString(R.string.auto_connect_listening), false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationCenter.ID_AUTO_CONNECT,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NotificationCenter.ID_AUTO_CONNECT, notification)
        }

        serviceScope.launch {
            combine(
                NetworkManager.connectionStatus,
                NetworkManager.isStreamingCurrent
            ) { status, streaming -> status to streaming }
                .distinctUntilChanged()
                .conflate()
                .collect { (status, streaming) ->
                    val text = if (streaming && status.isNotBlank()) {
                        status
                    } else {
                        getString(R.string.auto_connect_listening)
                    }
                    NotificationCenter.post(
                        this@AutoConnectService,
                        NotificationCenter.ID_AUTO_CONNECT,
                        buildNotification(text, streaming)
                    )
                    delay(UPDATE_THROTTLE_MS)
                }
        }
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (listenJob?.isActive == true) {
            return START_STICKY
        }

        AppLog.d("AutoConnect", "Service started, background loop running")

        listenJob = serviceScope.launch(Dispatchers.IO) {
            val settingsDataStore = SettingsDataStore(applicationContext)
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager

            while (isActive) {
                val prefs = settingsDataStore.settingsFlow.first()

                if (!prefs.autoConnectEnabled) {
                    AppLog.d("AutoConnect", "Auto-connect off, stopping the service")
                    stopSelf()
                    return@launch
                }

                if (NetworkManager.isStreamingCurrent.value || isConnecting) {
                    delay(2000)
                    continue
                }

                if (Wfas3Android.v3Enabled(applicationContext)) {
                    // WFAS v3: the paired server used last, found by probes only it
                    // recognises. The v2 entries are not tried: there is no silent
                    // fallback to the old protocol.
                    autoConnectV3(prefs)
                    delay(15_000)
                    continue
                }

                var targetServer: ServerInfo? = null
                var matchedEntry: AutoConnectEntry? = null
                val multicastLock = wifiManager.createMulticastLock("auto_connect_multicast_lock")
                multicastLock.setReferenceCounted(false)
                var openSocket: MulticastSocket? = null

                try {
                    multicastLock.acquire()
                    NetAddr.configureFamily(NetAddr.Family.fromKey(prefs.ipFamily))
                    val socket = MulticastSocket(null).applyOrClose {
                        reuseAddress = true
                        bind(InetSocketAddress(9091))
                        soTimeout = 5000
                    }
                    openSocket = socket

                    try {
                        val interfaces = NetworkInterface.getNetworkInterfaces().toList()
                        val wifiIface = if (prefs.networkInterface != "Auto") {
                            interfaces.firstOrNull { it.displayName == prefs.networkInterface || it.name == prefs.networkInterface }
                        } else {
                            interfaces.firstOrNull { it.isUp && !it.isLoopback && !it.isVirtual && it.name.contains("wlan") }
                        }
                        if (wifiIface != null) {
                            socket.networkInterface = wifiIface
                            AppLog.d("AutoConnect", "Network interface forced: ${wifiIface.name}")
                        }
                    } catch (e: Exception) {}

                    MulticastNet.joinAllGroups(socket)
                    AppLog.d("AutoConnect", "Multicast socket open, listening on port 9091")

                    val buffer = ByteArray(1024)
                    val packet = DatagramPacket(buffer, buffer.size)
                    val localIp = NetworkManager.getLocalIpAddress(applicationContext)
                    val joinedOn = MulticastNet.joinSignature()
                    var lookedAt = System.currentTimeMillis()

                    while (isActive && !NetworkManager.isStreamingCurrent.value && !isConnecting) {
                        try {
                            // A network that came up after the groups were joined.
                            if (System.currentTimeMillis() - lookedAt > 5000L) {
                                lookedAt = System.currentTimeMillis()
                                if (MulticastNet.joinSignature() != joinedOn) break
                            }
                            socket.receive(packet)
                            val message = String(packet.data, 0, packet.length).trim()
                            val remoteIp = packet.address.hostAddress

                            if (remoteIp != null && remoteIp != localIp && !NetAddr.isSelfAddress(remoteIp) && message.startsWith("WIFI_AUDIO_STREAMER_DISCOVERY")) {
                                AppLog.d("AutoConnect", "UDP from $remoteIp: $message")

                                val parts = message.split(";")
                                if (parts.size >= 4) {
                                    val isMulticast = parts[2].equals("MULTICAST", ignoreCase = true)
                                    val beaconPort = parts[3].toIntOrNull() ?: continue

                                    val currentSsid = NetworkManager.getCurrentSsid(applicationContext).trim().removePrefix("\"").removeSuffix("\"")
                                    val priorityList = AutoConnectEntry.parseList(prefs.autoConnectList)
                                    // Disabled entries are skipped, exactly as on the desktop.
                                    val validEntries = priorityList.filter { it.ip.isNotBlank() && it.enabled }

                                    // An entry tied to a network matches only when the
                                    // network name can be read and is the same. Android
                                    // hides the name without Location, and treating that
                                    // as a match made the filter a no-op: the saved IP on
                                    // any other network got the connection, and the
                                    // microphone with it.
                                    val isSsidUnknown = currentSsid == "<unknown ssid>" || currentSsid.isEmpty()
                                    var blockedByUnknownSsid: String? = null
                                    val matched = validEntries.firstOrNull { entry ->
                                        val cleanIp = entry.ip.trim()
                                        val cleanSsid = entry.ssid.trim().removePrefix("\"").removeSuffix("\"")
                                        if (cleanIp != remoteIp) return@firstOrNull false
                                        when {
                                            cleanSsid.isEmpty() -> true
                                            isSsidUnknown -> {
                                                blockedByUnknownSsid = cleanIp
                                                false
                                            }
                                            else -> cleanSsid == currentSsid
                                        }
                                    }
                                    val blockedIp = blockedByUnknownSsid
                                    if (matched == null && blockedIp != null && blockedIp != lastSsidHintIp) {
                                        lastSsidHintIp = blockedIp
                                        AppLog.w("AutoConnect", "SSID unreadable: entry $blockedIp is bound to a network, not connecting")
                                        NotificationCenter.post(
                                            this@AutoConnectService,
                                            NotificationCenter.ID_AUTO_CONNECT,
                                            buildNotification(getString(R.string.auto_connect_ssid_unreadable, blockedIp), false)
                                        )
                                    }
                                    // Only a configured, enabled entry is a target. An empty
                                    // list connects to nothing, matching the desktop, which
                                    // returns early when its target list is empty: an
                                    // unconfigured auto-connect must not latch onto whatever
                                    // server happens to be broadcasting on the network.
                                    if (matched != null) {
                                        val port = matched?.port ?: beaconPort
                                        AppLog.d("AutoConnect", "Match: connecting to $remoteIp:$port")
                                        val micTok = parts.firstOrNull { it.startsWith("mic=") }
                                            ?.removePrefix("mic=")
                                        targetServer = ServerInfo(
                                            remoteIp, isMulticast, port,
                                            serverSendsMic = micTok?.contains("tx") == true,
                                            serverWantsMic = micTok?.contains("rx") == true,
                                            fromBeacon = true,
                                            audioFormat = StreamAudioFormat.fromBeaconParts(parts)
                                        )
                                        matchedEntry = matched
                                        break
                                    }
                                }
                            }
                        } catch (e: SocketTimeoutException) {
                            continue
                        } catch (e: Exception) {
                            break
                        }
                    }

                    try {
                        MulticastNet.leaveAllGroups(socket)
                        socket.close()
                        AppLog.d("AutoConnect", "Socket closed")
                    } catch (e: Exception) {}

                } catch (e: Exception) {
                    // Closed before the wait, or every new try would leave one more.
                    runCatching { openSocket?.close() }
                    delay(3000)
                } finally {
                    runCatching { openSocket?.close() }
                    if (multicastLock.isHeld) {
                        multicastLock.release()
                    }
                }

                if (targetServer != null) {
                    isConnecting = true
                    NetworkManager.isServerStreaming = false

                    // The per-entry key, resolved from the Keystore-backed store at
                    // the moment of use, pre-seeds the client so a KEY-mode server
                    // authenticates without a prompt. No key ref -> empty, and the
                    // server may well be OFF/ASK. Not an invite, so clear that flag.
                    val resolvedKey = matchedEntry?.keyRef
                        ?.let { SecretStore.get(applicationContext).getAutoConnectKey(it) }
                    NetworkManager.clientPresharedKey = resolvedKey.orEmpty()
                    NetworkManager.clientKeyFromInvite = false
                    // With other servers in the list, a lost one is not waited for long.
                    NetworkManager.clientRecoveryWindowMs =
                        if (AutoConnectEntry.parseList(prefs.autoConnectList).count { it.ip.isNotBlank() && it.enabled } > 1)
                            LinkRecovery.SHORT_WINDOW_MS else LinkRecovery.WINDOW_MS

                    try {
                        AppLog.d("AutoConnect", "Starting the client service for ${targetServer.ip}")
                        val clientIntent = Intent(applicationContext, ClientService::class.java)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            applicationContext.startForegroundService(clientIntent)
                        } else {
                            applicationContext.startService(clientIntent)
                        }

                        NetworkManager.startClient(
                            context = applicationContext,
                            serverInfo = targetServer,
                            sampleRate = prefs.sampleRate,
                            channelConfig = prefs.channelConfig,
                            bufferSize = prefs.bufferSize,
                            sendMicrophone = prefs.sendClientMicrophone,
                            micPort = prefs.micPort,
                            networkInterfaceName = prefs.networkInterface,
                            connectionSoundEnabled = prefs.connectionSoundEnabled,
                            disconnectionSoundEnabled = prefs.disconnectionSoundEnabled,
                            onServerDisconnected = {
                                AppLog.d("AutoConnect", "Disconnection callback, state reset")
                                NetworkManager.isStreamingCurrent.value = false
                                val stopIntent = Intent(applicationContext, ClientService::class.java)
                                applicationContext.stopService(stopIntent)
                            }
                        )
                    } catch (e: Exception) {
                        NetworkManager.isStreamingCurrent.value = false
                        val stopIntent = Intent(applicationContext, ClientService::class.java)
                        applicationContext.stopService(stopIntent)
                    } finally {
                        isConnecting = false
                        while (NetworkManager.isStreamingCurrent.value) {
                            delay(5000)
                        }
                        AppLog.d("AutoConnect", "Disconnected, listening again")
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun autoConnectV3(prefs: com.cuscus.wifiaudiostreaming.data.AppSettings) {
        val ctx = applicationContext
        // A connection the user started is still searching or connecting: probing
        // the same server now would cancel its search.
        val cs = Wfas3Android.clientState.value
        if (cs !is com.cuscus.wifiaudiostreaming.wfas3.Wfas3ClientState.Idle &&
            cs !is com.cuscus.wifiaudiostreaming.wfas3.Wfas3ClientState.Stopped) return
        if (Wfas3Android.pairs.value.isEmpty() && Wfas3Android.ensure(ctx, prefs) == null) return
        val found = Wfas3Android.locate(ctx, 3000L)
        if (found.isEmpty()) return
        val slot = prefs.v3LastPair.takeIf { it in found.keys } ?: found.keys.singleOrNull() ?: return
        AppLog.d("AutoConnect", "WFAS v3: paired server $slot answered, connecting")
        val clientIntent = Intent(ctx, ClientService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(clientIntent)
        else ctx.startService(clientIntent)
        if (!Wfas3Android.connect(ctx, prefs, slot, found[slot], prefs.sendClientMicrophone)) {
            ctx.stopService(clientIntent)
        }
    }

    override fun onDestroy() {
        AppLog.d("AutoConnect", "Service destroyed")
        serviceScope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        NotificationCenter.cancel(this, NotificationCenter.ID_AUTO_CONNECT)
        super.onDestroy()
    }

    private fun buildNotification(statusText: String, streaming: Boolean) =
        NotificationCenter.autoConnectNotification(this, statusText, streaming)

    private companion object {
        const val UPDATE_THROTTLE_MS = 500L
    }
}