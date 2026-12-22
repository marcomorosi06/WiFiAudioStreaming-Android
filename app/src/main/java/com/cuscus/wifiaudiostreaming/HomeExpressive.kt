package com.cuscus.wifiaudiostreaming

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Podcasts
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialShapes
import androidx.graphics.shapes.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.cuscus.wifiaudiostreaming.data.AppSettings
import kotlin.math.min
import com.cuscus.wifiaudiostreaming.rtp.RtpSession
import com.cuscus.wifiaudiostreaming.rtp.RtpState
import com.cuscus.wifiaudiostreaming.snapcast.SnapStreamState
import com.cuscus.wifiaudiostreaming.snapcast.SnapcastReceiver

object HeroOrbAnchor {
    val bounds = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    val handoffActive = androidx.compose.runtime.mutableStateOf(false)
}

internal class MorphOutlineShape(
    private val morph: Morph,
    private val progress: Float,
    private val rotation: Float = 0f
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = morph.toPath(progress.coerceIn(0f, 1f)).asComposePath()
        val bounds = path.getBounds()
        if (bounds.width <= 0f || bounds.height <= 0f) {
            return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        }
        val scale = min(size.width / bounds.width, size.height / bounds.height)
        val matrix = Matrix()
        matrix.translate(size.width / 2f, size.height / 2f)
        matrix.rotateZ(rotation)
        matrix.scale(scale, scale)
        matrix.translate(
            -bounds.left - bounds.width / 2f,
            -bounds.top - bounds.height / 2f
        )
        path.transform(matrix)
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean =
        other is MorphOutlineShape &&
            other.morph === morph &&
            other.progress == progress &&
            other.rotation == rotation

    override fun hashCode(): Int =
        morph.hashCode() * 31 + progress.hashCode() * 31 + rotation.hashCode()
}

private enum class HeroPhase { Configuring, Ready, Searching, Live }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveHomeScreen(
    appSettings: AppSettings,
    isServer: Boolean,
    isStreaming: Boolean,
    connectionStatus: String,
    discoveredDevices: Map<String, ServerInfo>,
    isMulticastMode: Boolean,
    localIp: String,
    onMulticastModeChange: (Boolean) -> Unit,
    onToggleMode: (Boolean) -> Unit,
    onStartServer: () -> Unit,
    // Start without asking for the microphone permission (the user's choice, see the hero).
    onStartServerNoMic: () -> Unit = {},
    onStopServer: () -> Unit,
    onConnect: (ServerInfo) -> Unit,
    onConnectManual: (String) -> Unit,
    onRefresh: () -> Unit,
    onStreamInternalChange: (Boolean) -> Unit,
    onStreamMicChange: (Boolean) -> Unit,
    onSampleRateChange: (Int) -> Unit,
    onChannelConfigChange: (String) -> Unit,
    onBufferSizeChange: (Int) -> Unit,
    onSendClientMicrophoneChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onNetworkInterfaceChange: (String) -> Unit,
    onServerProtocolsChange: (Boolean, Int, Boolean) -> Unit,
    onHttpSettingsChange: (Int, Boolean) -> Unit,
    onToggleAutoConnectIp: (String) -> Unit,
    onSecurityChange: (String, String) -> Unit = { _, _ -> },
    onEncryptionChange: (Boolean) -> Unit = {},
    hasMicPermission: Boolean = true,
    onNoiseReductionChange: (Boolean, Int) -> Unit = { _, _ -> },
    usbLinkState: UsbLink.State = UsbLink.State(),
    onUsbModeChange: (Boolean) -> Unit = {},
    onOpenUsbTetherSettings: () -> Unit = {},
    onActivateWfas: () -> Unit = {},
    onScanQr: () -> Unit = {},
    onGenerateInvite: (Boolean) -> Unit = {},
    // WFAS v3 panels, given by the activity: server controls, the same while
    // streaming, and the paired servers of the client.
    v3ServerContent: @Composable () -> Unit = {},
    v3LiveServerContent: @Composable () -> Unit = {},
    v3ClientContent: @Composable () -> Unit = {}
) {
    val sourceReady = appSettings.streamInternal || appSettings.streamMic
    val v3 = Wfas3Settings.isV3(appSettings)

    /*
     * Ricevere e' ricevere, da qualunque protocollo arrivi.
     *
     * Una sessione Snapcast attiva e' una sessione a tutti gli effetti: deve
     * accendere la stessa schermata del client WFAS, con la stessa forma viva
     * in alto, o l'app direbbe "sto cercando" mentre sta suonando. Quel che
     * cambia e' il segno al centro della forma, perche' sapere da dove arriva
     * l'audio e' l'unica differenza che conta davvero.
     */
    val snapServer by SnapcastReceiver.server.collectAsState()
    val snapLive = snapServer != null

    val rtpSource by RtpSession.source.collectAsState()
    val rtpLive = rtpSource != null

    val live = isStreaming || snapLive || rtpLive

    // Il cavo vince su tutto, da tutte e due le parti: se l'audio passa di li'
    // e' la prima cosa da sapere -- spiega la latenza, spiega perche' il wifi
    // non c'entra, e si vede prima di leggere qualunque scritta.
    // WFAS v3 with USB on is kept to the cable: every session it has is on it.
    val v3Cable by Wfas3Android.cable.collectAsState()
    val usbSession = (usbLinkState.isReady && NetworkManager.sessionUsesUsb()) ||
        (v3 && live && v3Cable == Wfas3Android.CableState.UP)

    // WFAS sulla rete: sempre, mai, o mai finche' c'e' il cavo. Serve qui
    // perche' un server con WFAS spento sta trasmettendo lo stesso -- con
    // RTP, HTTP, DLNA o Snapcast -- e la forma deve dire con cosa, invece di
    // mostrare il logo di un protocollo che in quel momento e' spento.
    val wfasOnNetwork = when (appSettings.wfasMode.uppercase()) {
        WfasPolicy.MODE_OFF -> false
        WfasPolicy.MODE_ALWAYS -> true
        else -> !usbLinkState.isReady
    }
    val otherProtocols = buildList<LiveProtocol> {
        if (appSettings.rtpEnabled) add(LiveProtocol.RTP)
        if (appSettings.httpEnabled) add(LiveProtocol.HTTP)
        if (appSettings.dlnaEnabled) add(LiveProtocol.DLNA)
        if (appSettings.snapcastEnabled) add(LiveProtocol.SNAPCAST)
    }
    // Uno a caso fra quelli accesi, e quello resta per tutta la sessione:
    // sceglierlo a ogni ridisegno sarebbe uno sfarfallio, sceglierlo una volta
    // per sempre farebbe credere che gli altri non ci siano. Si ritira quando
    // cambia l'elenco o quando si riparte.
    val serverMark = remember(otherProtocols, isStreaming) {
        otherProtocols.randomOrNull() ?: LiveProtocol.WFAS
    }

    val liveProtocol = when {
        usbSession -> LiveProtocol.USB
        snapLive -> LiveProtocol.SNAPCAST
        rtpLive -> LiveProtocol.RTP
        isServer && !wfasOnNetwork -> serverMark
        else -> LiveProtocol.WFAS
    }

    val heroContext = LocalContext.current
    val snapStream by SnapcastReceiver.streamStatus.collectAsState()

    /*
     * Il pulsante nella forma ferma quel che si sta ascoltando ADESSO.
     *
     * Prima chiamava sempre onStopServer, che per una sessione Snapcast e' la
     * cosa sbagliata: fermerebbe il server WFAS — magari acceso, magari no — e
     * lascerebbe la musica dove sta. Un pulsante di stop che non ferma quel che
     * si sente e' peggio di nessun pulsante.
     */
    val onStopLive: () -> Unit = when {
        snapLive -> ({ stopSnapcastSession(heroContext) })
        rtpLive -> ({ stopRtpSession(heroContext) })
        else -> onStopServer
    }

    // Sotto il titolo va detto cosa sta succedendo davvero: lo stato della
    // connessione WFAS non racconta niente di una sessione Snapcast.
    val rtpStatus by RtpSession.status.collectAsState()

    val heroStatus = if (rtpLive) {
        val state = stringResource(
            when (rtpStatus.state) {
                RtpState.WAITING -> R.string.rtp_state_waiting
                RtpState.PLAYING -> R.string.rtp_state_playing
                RtpState.ERROR -> R.string.rtp_state_error
                RtpState.IDLE -> R.string.rtp_state_idle
            }
        )
        listOfNotNull(state, rtpSource?.displayName()).joinToString("  ·  ")
    } else if (snapLive) {
        val state = stringResource(
            when (snapStream.state) {
                SnapStreamState.CONNECTING -> R.string.snap_state_connecting
                SnapStreamState.BUFFERING -> R.string.snap_state_buffering
                SnapStreamState.PLAYING -> R.string.snap_state_playing
                SnapStreamState.ERROR -> R.string.snap_state_error
                SnapStreamState.IDLE -> R.string.snap_state_idle
            }
        )
        listOfNotNull(state, snapServer?.displayName()).joinToString("  ·  ")
    } else {
        connectionStatus
    }

    val phase = when {
        live -> HeroPhase.Live
        isServer && sourceReady -> HeroPhase.Ready
        isServer -> HeroPhase.Configuring
        else -> HeroPhase.Searching
    }

    val accent by animateColorAsState(
        targetValue = when (phase) {
            HeroPhase.Live -> MaterialTheme.colorScheme.primary
            HeroPhase.Ready -> MaterialTheme.colorScheme.tertiary
            HeroPhase.Searching -> MaterialTheme.colorScheme.secondary
            HeroPhase.Configuring -> MaterialTheme.colorScheme.outline
        },
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "HomeAccent"
    )

    val canvasColor by animateColorAsState(
        targetValue = if (live) MaterialTheme.colorScheme.surfaceContainerLowest
        else MaterialTheme.colorScheme.background,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "HomeCanvas"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasColor)
    ) {
        val blackoutActive = BlackoutController.active.value
        val spectrumEnabled = appSettings.backgroundSpectrumEnabled &&
                (!appSettings.backgroundSpectrumBlackoutOnly || blackoutActive)

        // ── Ambient spectrum background – Z layer right above canvasColor ─────
        AmbientSpectrumBackground(
            isStreaming = live,
            enabled = spectrumEnabled,
            style = appSettings.backgroundSpectrumStyle,
            groove = appSettings.backgroundSpectrumGroove,
            isOutlined = blackoutActive,
            modifier = Modifier.matchParentSize()
        )

        Scaffold(containerColor = Color.Transparent) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            HomeMasthead(
                isServer = isServer,
                accent = accent,
                onOpenSettings = onOpenSettings
            )

            StateHero(
                phase = phase,
                protocol = liveProtocol,
                isServer = isServer,
                accent = accent,
                connectionStatus = heroStatus,
                localIp = localIp,
                hasMicPermission = hasMicPermission,
                usbConnected = usbSession,
                keyMissing = !v3 && SecurityMode.requiresKey(appSettings.securityMode) &&
                        !appSettings.qrPairingEnabled &&
                        appSettings.authKey.isBlank(),
                canStartServer = WfasPolicy.canStartServerWith(
                    appSettings.wfasMode,
                    appSettings.usbModeEnabled,
                    usbLinkState.isReady,
                    appSettings.rtpEnabled,
                    appSettings.httpEnabled,
                    appSettings.dlnaEnabled,
                    appSettings.snapcastEnabled
                ),
                onActivateWfas = onActivateWfas,
                onStartServer = onStartServer,
                onStartServerNoMic = onStartServerNoMic,
                onStopServer = onStopLive
            )

            Spacer(Modifier.height(28.dp))

            AnimatedVisibility(
                visible = !live,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Column {
                    ModeSwitcher(
                        isServer = isServer,
                        enabled = !live,
                        onToggleMode = { serverMode ->
                            onToggleMode(serverMode)
                            if (!serverMode) onRefresh()
                        }
                    )
                    Spacer(Modifier.height(28.dp))
                }
            }

            AnimatedVisibility(
                visible = isStreaming,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                LiveControls(
                    isServer = isServer,
                    localIp = localIp,
                    accent = accent,
                    sendClientMicrophone = appSettings.sendClientMicrophone,
                    developerMode = appSettings.developerMode,
                    noiseReductionEnabled = appSettings.noiseReductionEnabled,
                    noiseReductionStrength = appSettings.noiseReductionStrength,
                    onNoiseReductionChange = onNoiseReductionChange,
                    isMulticast = isMulticastMode || appSettings.rtpEnabled || appSettings.httpEnabled || appSettings.dlnaEnabled || appSettings.snapcastEnabled,
                    qrPairingEnabled = !v3 && appSettings.qrPairingEnabled &&
                            SecurityMode.requiresKey(appSettings.securityMode),
                    onGenerateInvite = {
                        onGenerateInvite(
                            isMulticastMode || appSettings.rtpEnabled || appSettings.httpEnabled || appSettings.dlnaEnabled || appSettings.snapcastEnabled
                        )
                    }
                )
            }

            AnimatedVisibility(
                visible = snapLive,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                SnapcastSessionSection()
            }

            AnimatedVisibility(
                visible = rtpLive,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                RtpSessionSection()
            }

            AnimatedVisibility(
                visible = isServer && !isStreaming,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
                    ExpressiveSourceSection(
                        streamInternal = appSettings.streamInternal,
                        streamMic = appSettings.streamMic,
                        isMulticast = isMulticastMode,
                        rtpEnabled = appSettings.rtpEnabled,
                        httpEnabled = appSettings.httpEnabled,
                        dlnaEnabled = appSettings.dlnaEnabled,
                        snapcastEnabled = appSettings.snapcastEnabled,
                        securityMode = SecurityMode.uiMode(
                            appSettings.securityMode,
                            appSettings.qrPairingEnabled
                        ),
                        authKey = appSettings.authKey,
                        encryptionEnabled = appSettings.encryptionEnabled,
                        accent = accent,
                        onStreamInternalChange = onStreamInternalChange,
                        onStreamMicChange = onStreamMicChange,
                        onMulticastChange = onMulticastModeChange,
                        onSecurityChange = onSecurityChange,
                        onEncryptionChange = onEncryptionChange,
                        showV2Security = !v3,
                        showTransmission = !v3
                    )
                    if (v3) v3ServerContent()
                    ExpressiveUsbSection(
                        isServer = true,
                        enabled = appSettings.usbModeEnabled,
                        linkState = usbLinkState,
                        accent = accent,
                        onEnabledChange = onUsbModeChange,
                        onOpenTetherSettings = onOpenUsbTetherSettings,
                        v3 = v3
                    )
                }
            }

            AnimatedVisibility(
                visible = isServer && isStreaming && v3,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Column {
                    Spacer(Modifier.height(20.dp))
                    v3LiveServerContent()
                }
            }

            AnimatedVisibility(
                visible = isServer && isStreaming && appSettings.rtpEnabled,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Column {
                    Spacer(Modifier.height(20.dp))
                    ExpressiveRtpSdpBanner(
                        port = appSettings.rtpPort,
                        sampleRate = appSettings.sampleRate,
                        channels = if (appSettings.channelConfig == "STEREO") 2 else 1,
                        networkInterface = appSettings.networkInterface
                    )
                }
            }

            AnimatedVisibility(
                visible = isServer && isStreaming && appSettings.httpEnabled,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Column {
                    Spacer(Modifier.height(20.dp))
                    ExpressiveHttpBanner(
                        ip = localIp,
                        port = appSettings.httpPort,
                        preferLan = appSettings.httpPreferLanAddress
                    )
                }
            }

            AnimatedVisibility(
                visible = isServer && isStreaming && appSettings.dlnaEnabled,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Column {
                    Spacer(Modifier.height(20.dp))
                    ExpressiveDlnaBanner(
                        ip = localIp,
                        port = appSettings.dlnaPort,
                        formatPreference = DlnaFormatPreference.fromId(appSettings.dlnaFormat),
                        hasSelection = appSettings.dlnaDevices.isNotEmpty()
                    )
                }
            }

            AnimatedVisibility(
                visible = isServer && isStreaming && appSettings.snapcastEnabled,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Column {
                    Spacer(Modifier.height(20.dp))
                    ExpressiveSnapcastBanner(ip = localIp)
                }
            }

            AnimatedVisibility(
                visible = !isServer && !live,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(280, delayMillis = 60)),
                exit = shrinkVertically(tween(240, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
                    // With v3 the paired servers come first: one tap and it plays.
                    if (v3) v3ClientContent()

                    ExpressiveClientOptionsSection(
                        sendMicrophone = appSettings.sendClientMicrophone,
                        accent = accent,
                        onSendMicrophoneChange = onSendClientMicrophoneChange
                    )

                    if (v3) {
                        // Everything below is a different way in, and each says
                        // which protocol it uses, so that nobody coming from v2
                        // takes it for the v3 list above.
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionHeader(stringResource(R.string.home_other_ways), accent)
                            Disclosure(
                                key = "home.address",
                                icon = Icons.Outlined.Dns,
                                title = stringResource(R.string.home_addr_title),
                                detail = stringResource(R.string.home_addr_desc)
                            ) {
                                ManualAddressField(showQr = false, onScanQr = onScanQr, onConnectManual = onConnectManual)
                            }
                            ExpressiveUsbSection(
                                isServer = false,
                                enabled = appSettings.usbModeEnabled,
                                linkState = usbLinkState,
                                accent = accent,
                                onEnabledChange = onUsbModeChange,
                                onOpenTetherSettings = onOpenUsbTetherSettings,
                                folded = true,
                                v3 = true
                            )
                            val legacyCount = discoveredDevices.size
                            Disclosure(
                                key = "home.legacy",
                                icon = Icons.Outlined.History,
                                title = stringResource(R.string.home_legacy_title),
                                detail = stringResource(R.string.home_legacy_desc),
                                badge = if (legacyCount > 0) stringResource(R.string.home_legacy_found, legacyCount) else null
                            ) {
                                ExpressiveDiscoverySection(
                                    devices = discoveredDevices,
                                    accent = accent,
                                    onConnect = onConnect,
                                    onRefresh = onRefresh,
                                    legacy = true
                                )
                            }
                        }
                    } else {
                        ExpressiveUsbSection(
                            isServer = false,
                            enabled = appSettings.usbModeEnabled,
                            linkState = usbLinkState,
                            accent = accent,
                            onEnabledChange = onUsbModeChange,
                            onOpenTetherSettings = onOpenUsbTetherSettings
                        )
                        Column {
                            SectionHeader(stringResource(R.string.manual_ip_hint), accent)
                            ManualAddressField(showQr = true, onScanQr = onScanQr, onConnectManual = onConnectManual)
                        }
                        ExpressiveDiscoverySection(
                            devices = discoveredDevices,
                            accent = accent,
                            onConnect = onConnect,
                            onRefresh = onRefresh,
                            legacy = false
                        )
                    }

                    // Gli impianti Snapcast stanno nella stessa schermata dei
                    // server WFAS — la domanda e' la stessa, "a cosa mi
                    // collego" — ma con un colore diverso, perche' sono un'altra
                    // famiglia e provarci con la chiave sbagliata fa perdere
                    // tempo. Si porta tutto da solo: stato, ricerca e sessione
                    // vivono piu' a lungo di questa schermata.
                    SnapcastClientSection(appSettings = appSettings)

                    // RTP non si annuncia in rete: non c'e' niente da scoprire,
                    // solo un indirizzo che qualcuno ti ha dato. Sta sotto
                    // Snapcast per questo — e' il modo piu' manuale dei tre.
                    RtpClientSection(appSettings = appSettings)
                }
            }

            Spacer(Modifier.height(40.dp))
        }
    } // end Scaffold
    } // end ambient Box
}

/**
 * The address field. [showQr] adds the v2 invite scanner; v3 codes are
 * scanned from the pairing dialog of v3.
 */
@Composable
private fun ManualAddressField(showQr: Boolean, onScanQr: () -> Unit, onConnectManual: (String) -> Unit) {
    var manualIp by rememberSaveable { mutableStateOf("") }
    Column {
        if (showQr) OutlinedButton(
            onClick = onScanQr,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
        ) {
            Icon(
                Icons.Outlined.QrCodeScanner,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.qr_scan_button),
                fontWeight = FontWeight.Bold
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = manualIp,
                onValueChange = { manualIp = it },
                placeholder = { Text("192.168.1.10  /  [fd00::1]") },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = FontFamily.Monospace
                ),
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(20.dp)
            )
            val haptics = rememberAppHaptics()
            FilledTonalIconButton(
                onClick = {
                    haptics.confirm()
                    onConnectManual(manualIp)
                },
                enabled = manualIp.isNotBlank(),
                modifier = Modifier.size(56.dp)
            ) {
                Icon(
                    Icons.Outlined.Podcasts,
                    contentDescription = stringResource(R.string.connect_button_description)
                )
            }
        }
    }
}

@Composable
private fun HomeMasthead(
    isServer: Boolean,
    accent: Color,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(if (isServer) R.string.send_title else R.string.receive_title).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                color = accent
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val haptics = rememberAppHaptics()
        IconButton(onClick = { haptics.tap(); onOpenSettings() }) {
            Icon(
                Icons.Outlined.Settings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StateHero(
    phase: HeroPhase,
    protocol: LiveProtocol,
    isServer: Boolean,
    accent: Color,
    connectionStatus: String,
    localIp: String,
    hasMicPermission: Boolean,
    canStartServer: Boolean = true,
    keyMissing: Boolean = false,
    usbConnected: Boolean = false,
    spectrumActive: Boolean = false,
    onActivateWfas: () -> Unit = {},
    onStartServer: () -> Unit,
    onStartServerNoMic: () -> Unit = {},
    onStopServer: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val live = phase == HeroPhase.Live

    val targetShape = when (phase) {
        HeroPhase.Configuring -> MaterialShapes.Circle
        HeroPhase.Searching -> MaterialShapes.Cookie9Sided
        HeroPhase.Ready -> MaterialShapes.Sunny
        HeroPhase.Live -> MaterialShapes.Cookie12Sided
    }

    var fromShape by remember { mutableStateOf(targetShape) }
    var toShape by remember { mutableStateOf(targetShape) }
    val morphProgressAnim = remember { Animatable(1f) }
    val tapScale = remember { Animatable(1f) }
    val tapSpin = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    suspend fun morphTo(target: RoundedPolygon, bouncy: Boolean) {
        if (target === toShape) return
        fromShape = toShape
        toShape = target
        try {
            morphProgressAnim.snapTo(0f)
            morphProgressAnim.animateTo(
                targetValue = 1f,
                animationSpec = if (bouncy) spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                ) else tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        } finally {
            withContext(NonCancellable) { morphProgressAnim.snapTo(1f) }
        }
    }

    LaunchedEffect(targetShape) {
        morphTo(targetShape, bouncy = false)
    }

    val morph = remember(fromShape, toShape) { Morph(fromShape, toShape) }
    val morphProgress = morphProgressAnim.value

    val onOrbTap: () -> Unit = {
        haptics.press()
        scope.launch { morphTo(randomExpressiveShape(exclude = toShape), bouncy = true) }
        scope.launch {
            tapScale.snapTo(0.86f)
            tapScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioHighBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        scope.launch {
            tapSpin.animateTo(
                targetValue = tapSpin.value + 72f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessVeryLow
                )
            )
        }
    }

    var boost by remember { mutableStateOf(0f) }
    var extraSpin by remember { mutableStateOf(0f) }
    var spinJob by remember { mutableStateOf<Job?>(null) }

    suspend fun runSpinBoost() {
        var last = withFrameNanos { it }
        var held = 0f
        var untilNextPulse = 0f
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
            last = now

            held += dt
            boost = (held / 5f).coerceAtMost(1f)
            extraSpin += dt * boost * boost * 2200f

            untilNextPulse -= dt
            if (untilNextPulse <= 0f) {
                when {
                    boost > 0.85f -> haptics.longPress()
                    boost > 0.60f -> haptics.confirm()
                    boost > 0.30f -> haptics.tap()
                    else -> haptics.tick()
                }
                untilNextPulse = 0.26f - 0.215f * boost
            }
        }
    }

    suspend fun decaySpinBoost() {
        var last = withFrameNanos { it }
        while (boost > 0.002f) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
            last = now
            boost = (boost - dt * 0.7f).coerceAtLeast(0f)
            extraSpin += dt * boost * boost * 2200f
        }
        boost = 0f
    }

    val infinite = rememberInfiniteTransition(label = "HeroInfinite")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(28000, easing = LinearEasing)),
        label = "HeroSpin"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            tween(1900, easing = EaseInOutSine),
            RepeatMode.Reverse
        ),
        label = "HeroBreathe"
    )

    val orbSize by animateDpAsState(
        targetValue = if (live) 204.dp else 180.dp,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "HeroOrbSize"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val sessionEncrypted by NetworkManager.sessionEncryptedLive.collectAsState()

        val handoffReveal by animateFloatAsState(
            targetValue = if (HeroOrbAnchor.handoffActive.value) 0f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "HeroIconReveal"
        )

        Box(
            modifier = Modifier.heightIn(min = 232.dp),
            contentAlignment = Alignment.Center
        ) {
            if (live) {
                Box(
                    modifier = Modifier
                        .size(orbSize)
                        .graphicsLayer {
                            val halo = 1.18f + (breathe - 1f) * 2.2f + boost * 0.22f
                            scaleX = halo
                            scaleY = halo
                            alpha = if (HeroOrbAnchor.handoffActive.value) 0f
                            else 0.16f + boost * 0.34f
                            rotationZ = -(spin + extraSpin) * 0.6f
                        }
                        .skinnedFill(accent, MorphOutlineShape(morph, morphProgress))
                )
            }

            Box(
                modifier = Modifier
                    .size(orbSize)
                    .onGloballyPositioned { HeroOrbAnchor.bounds.value = it.boundsInRoot() }
                    .graphicsLayer {
                        rotationZ = (if (live) spin else 0f) + tapSpin.value + extraSpin
                        val s = (if (live) breathe else 1f) * tapScale.value * (1f + boost * 0.08f)
                        scaleX = s
                        scaleY = s
                        alpha = if (HeroOrbAnchor.handoffActive.value) 0f else 1f
                    }
                    .skinnedFill(
                        Brush.linearGradient(
                            colors = listOf(
                                accent.copy(alpha = if (live) 0.95f else 0.30f),
                                accent.copy(alpha = if (live) 0.45f else 0.14f)
                            )
                        ),
                        MorphOutlineShape(morph, morphProgress)
                    )
                    .pointerInput(live) {
                        detectTapGestures(
                            onPress = {
                                if (live) {
                                    spinJob?.cancel()
                                    spinJob = scope.launch { runSpinBoost() }
                                    tryAwaitRelease()
                                    spinJob?.cancel()
                                    spinJob = scope.launch { decaySpinBoost() }
                                } else {
                                    tryAwaitRelease()
                                }
                            },
                            onTap = { if (!live) onOrbTap() }
                        )
                    }
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = sessionEncrypted && !HeroOrbAnchor.handoffActive.value,
                enter = scaleIn(
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                    initialScale = 0.4f
                ) + fadeIn(tween(280, delayMillis = 120)),
                exit = scaleOut(tween(140), targetScale = 0.6f) + fadeOut(tween(90)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = orbSize * 0.30f, y = orbSize * 0.34f)
            ) {
                EncryptedBadge()
            }

            AnimatedContent(
                targetState = phase to protocol,
                transitionSpec = {
                    (fadeIn(tween(220)) + scaleIn(initialScale = 0.6f)).togetherWith(
                        fadeOut(tween(160)) + scaleOut(targetScale = 0.6f)
                    )
                },
                label = "HeroIcon",
                modifier = Modifier.graphicsLayer {
                    scaleX = tapScale.value * handoffReveal
                    scaleY = tapScale.value * handoffReveal
                    alpha = handoffReveal
                }
            ) { (p, proto) ->
                val tint = if (live) MaterialTheme.colorScheme.surfaceContainerLowest else accent
                val markSize = if (live) 76.dp else 60.dp
                // In sessione il segno dice il protocollo; fuori sessione dice
                // la fase, perche' li' non c'e' ancora nessun protocollo da dire.
                val protocolMark = if (p == HeroPhase.Live) proto.drawable() else null
                val protocolIcon = if (p == HeroPhase.Live) proto.icon() else null
                if (protocolMark != null) {
                    Icon(
                        painter = painterResource(id = protocolMark),
                        contentDescription = null,
                        modifier = Modifier.size(markSize),
                        tint = tint
                    )
                } else {
                    Icon(
                        imageVector = protocolIcon ?: when (p) {
                            HeroPhase.Live -> Icons.Outlined.GraphicEq
                            HeroPhase.Ready -> Icons.Outlined.WifiTethering
                            HeroPhase.Searching -> Icons.Outlined.Podcasts
                            HeroPhase.Configuring -> Icons.Outlined.Info
                        },
                        contentDescription = null,
                        modifier = Modifier.size(markSize),
                        tint = tint
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedContent(
                targetState = phase,
                transitionSpec = {
                    ContentTransform(
                        targetContentEnter = fadeIn(tween(260, delayMillis = 90)),
                        initialContentExit = fadeOut(tween(140)),
                        sizeTransform = SizeTransform(clip = false)
                    )
                },
                label = "HeroHeadline"
            ) { p ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = when (p) {
                            HeroPhase.Live -> stringResource(R.string.streaming_active).trimEnd('.', '…')
                            HeroPhase.Ready -> stringResource(R.string.ready_to_stream)
                            HeroPhase.Searching -> stringResource(R.string.waiting_for_server).trimEnd('.', '…')
                            HeroPhase.Configuring -> stringResource(R.string.select_source_text)
                        },
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Black,
                        lineHeight = 40.sp,
                        letterSpacing = (-1).sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = when (p) {
                            HeroPhase.Ready -> localIp
                            HeroPhase.Searching -> stringResource(R.string.find_device_text)
                            else -> connectionStatus
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = if (p == HeroPhase.Ready) FontFamily.Monospace else FontFamily.Default,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        var showMicExplanation by remember { mutableStateOf(false) }
        var showMicBypass by remember { mutableStateOf(false) }

        if (isServer && phase == HeroPhase.Ready && !hasMicPermission) {
            Spacer(Modifier.height(16.dp))
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MicOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.mic_permission_required),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    MicChipButton(stringResource(R.string.mic_permission_why_button)) {
                        haptics.tap()
                        showMicExplanation = true
                    }
                    Spacer(Modifier.width(6.dp))
                    MicChipButton(stringResource(R.string.mic_permission_bypass_button)) {
                        haptics.tap()
                        showMicBypass = true
                    }
                }
            }
        }

        if (showMicBypass) {
            ExpressiveConfirmDialog(
                icon = Icons.Outlined.MicOff,
                title = stringResource(R.string.mic_permission_bypass_title),
                body = stringResource(R.string.mic_permission_bypass_body),
                confirmLabel = stringResource(R.string.mic_permission_bypass_confirm),
                dismissLabel = stringResource(R.string.cancel),
                onConfirm = {
                    showMicBypass = false
                    haptics.confirm()
                    onStartServerNoMic()
                },
                onDismiss = { showMicBypass = false }
            )
        }

        if (showMicExplanation) {
            ExpressiveInfoDialog(
                icon = Icons.Outlined.MicOff,
                accent = MaterialTheme.colorScheme.error,
                title = stringResource(R.string.mic_permission_explanation_title),
                body = stringResource(R.string.mic_permission_explanation_body),
                confirmLabel = stringResource(R.string.cancel),
                onDismiss = { showMicExplanation = false }
            )
        }

        if (live) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(
                    if (usbConnected) R.string.link_connected_usb
                    else R.string.link_connected_wireless
                ),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.Black,
                color = if (usbConnected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        val outlinedSkin = LocalOutlinedSkin.current

        if ((isServer || live) && !(live && outlinedSkin)) {
            Spacer(Modifier.height(if (live) 12.dp else 28.dp))
            HeroActionButton(
                live = live,
                enabled = live || (phase == HeroPhase.Ready && canStartServer && !keyMissing),
                accent = accent,
                onClick = {
                    if (live) haptics.reject() else haptics.confirm()
                    if (live) onStopServer() else onStartServer()
                }
            )

            AnimatedVisibility(
                visible = isServer && !live && canStartServer && keyMissing,
                enter = expandVertically(tween(280, easing = FastOutSlowInEasing)) + fadeIn(tween(240, delayMillis = 60)),
                exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
            ) {
                Column {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.server_key_required_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.server_key_required_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isServer && !live && !canStartServer,
                enter = expandVertically(tween(280, easing = FastOutSlowInEasing)) + fadeIn(tween(240, delayMillis = 60)),
                exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
            ) {
                Column {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.wfas_no_protocol_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.wfas_no_protocol_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.height(12.dp))
                                FilledTonalButton(
                                    onClick = { haptics.confirm(); onActivateWfas() },
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.12f),
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                ) {
                                    Text(
                                        text = stringResource(R.string.wfas_activate_action),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One of the small buttons on the microphone chip of the hero. */
@Composable
private fun MicChipButton(text: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.12f),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun HeroActionButton(
    live: Boolean,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val corner by animateDpAsState(
        targetValue = if (live) 20.dp else 42.dp,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "HeroActionCorner"
    )
    val container by animateColorAsState(
        targetValue = if (live) MaterialTheme.colorScheme.errorContainer else accent,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "HeroActionContainer"
    )
    val content by animateColorAsState(
        targetValue = if (live) MaterialTheme.colorScheme.onErrorContainer
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "HeroActionContent"
    )

    val outlined = LocalOutlinedSkin.current
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (outlined) Color.Transparent else container,
            contentColor = if (outlined) OutlinedSkin.content else content,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        ),
        border = if (outlined) BorderStroke(OutlinedSkin.width, OutlinedSkin.stroke) else null,
        contentPadding = ButtonDefaults.ContentPadding,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
    ) {
        AnimatedContent(
            targetState = live,
            transitionSpec = {
                (fadeIn(tween(200)) + scaleIn(initialScale = 0.7f)).togetherWith(
                    fadeOut(tween(140)) + scaleOut(targetScale = 0.7f)
                )
            },
            label = "HeroActionIcon"
        ) { streaming ->
            Icon(
                imageVector = if (streaming) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = stringResource(
                if (live) R.string.stop_streaming_button else R.string.start_server_button
            ),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModeSwitcher(
    isServer: Boolean,
    enabled: Boolean,
    onToggleMode: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        ExpressiveModeButton(
            icon = Icons.Outlined.Download,
            selectedIcon = Icons.Outlined.Download,
            title = stringResource(R.string.receive_title),
            subtitle = stringResource(R.string.receive_subtitle),
            isSelected = !isServer,
            onClick = { onToggleMode(false) },
            enabled = enabled,
            modifier = Modifier.weight(1f),
            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
        )
        ExpressiveModeButton(
            icon = Icons.Outlined.Upload,
            selectedIcon = Icons.Outlined.Upload,
            title = stringResource(R.string.send_title),
            subtitle = stringResource(R.string.send_subtitle),
            isSelected = isServer,
            onClick = { onToggleMode(true) },
            enabled = enabled,
            modifier = Modifier.weight(1f),
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
        )
    }
}

@Composable
private fun LiveControls(
    isServer: Boolean,
    localIp: String,
    accent: Color,
    sendClientMicrophone: Boolean,
    developerMode: Boolean = false,
    noiseReductionEnabled: Boolean = false,
    noiseReductionStrength: Int = 50,
    onNoiseReductionChange: (Boolean, Int) -> Unit = { _, _ -> },
    isMulticast: Boolean = false,
    qrPairingEnabled: Boolean = false,
    onGenerateInvite: () -> Unit = {}
) {
    val clipboard = LocalClipboardManager.current
    val haptics = rememberAppHaptics()

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (isServer && localIp.isNotEmpty() && localIp != "0.0.0.0") {
            ExpressiveIpCopyButton(
                localIp = localIp,
                accent = accent
            )
        }

        val peerConnected by NetworkManager.unicastPeerConnected.collectAsState()

        AnimatedVisibility(
            visible = isServer && qrPairingEnabled && (isMulticast || !peerConnected),
            enter = expandVertically(
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
            ) + fadeIn(tween(240, delayMillis = 60)),
            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
        ) {
            QrInviteAction(
                isMulticast = isMulticast,
                accent = accent,
                onClick = onGenerateInvite
            )
        }

        val outlinedSkin = LocalOutlinedSkin.current

        if (!isServer && sendClientMicrophone) {
            val muted by NetworkManager.isMicMuted.collectAsState()
            FilledTonalButton(
                onClick = {
                    haptics.toggle(muted)
                    NetworkManager.isMicMuted.value = !muted
                },
                shape = RoundedCornerShape(24.dp),
                border = if (outlinedSkin) BorderStroke(OutlinedSkin.width, OutlinedSkin.stroke) else null,
                colors = if (muted) ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) else ButtonDefaults.filledTonalButtonColors()
            ) {
                Icon(if (muted) Icons.Filled.MicOff else Icons.Filled.Mic, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (muted) R.string.mic_muted else R.string.mic_active))
            }
        }

        if (!isServer) {
            if (!outlinedSkin) {
                FilledTonalButton(
                    onClick = {
                        haptics.longPress()
                        BlackoutController.show()
                    },
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.Filled.DarkMode, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.blackout_button))
                }
            }

            // The noise reduction works on v2 streams only: hidden while a v3 session plays.
            val v3Session by Wfas3Android.clientState.collectAsState()
            val v3Playing = v3Session !is com.cuscus.wifiaudiostreaming.wfas3.Wfas3ClientState.Idle &&
                v3Session !is com.cuscus.wifiaudiostreaming.wfas3.Wfas3ClientState.Stopped
            if (developerMode && !v3Playing) {
                var nrLastTap by remember { mutableStateOf(0L) }
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned {
                            BlackoutController.interactiveBounds.value = it.boundsInRoot()
                        }
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = if (noiseReductionEnabled) accent
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.nr_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Switch(
                                checked = noiseReductionEnabled,
                                onCheckedChange = {
                                    haptics.toggle(it)
                                    BlackoutController.poke()
                                    onNoiseReductionChange(it, noiseReductionStrength)
                                }
                            )
                        }
                        AnimatedVisibility(visible = noiseReductionEnabled) {
                            Column {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.nr_strength, noiseReductionStrength),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent
                                )
                                var lastNrStep by remember { mutableStateOf(noiseReductionStrength) }
                                var nrDragging by remember { mutableStateOf(false) }
                                Slider(
                                    value = noiseReductionStrength.toFloat(),
                                    onValueChange = { v ->
                                        if (!nrDragging) {
                                            nrDragging = true
                                            haptics.gestureStart()
                                        }
                                        val step = v.toInt()
                                        if (step != lastNrStep) {
                                            lastNrStep = step
                                            BlackoutController.poke()
                                            if (step == 0 || step == 100) haptics.confirm()
                                            else haptics.tick()
                                        }
                                        onNoiseReductionChange(true, step)
                                    },
                                    onValueChangeFinished = {
                                        nrDragging = false
                                        BlackoutController.poke()
                                        haptics.gestureEnd()
                                    },
                                    valueRange = 0f..100f,
                                    steps = 19,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            if (!outlinedSkin) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.playback_keep_open_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (isServer) {
            val volume by NetworkManager.serverVolume.collectAsState()
            ExpressiveVolumeSlider(
                volume = volume,
                onVolumeChange = { NetworkManager.serverVolume.value = it },
                accent = accent,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
