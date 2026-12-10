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
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.cuscus.wifiaudiostreaming.data.AppSettings
import com.cuscus.wifiaudiostreaming.data.SettingsDataStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cuscus.wifiaudiostreaming.ui.theme.WiFiAudioStreamingTheme
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.cuscus.wifiaudiostreaming.scripting.AutomationGate
import com.cuscus.wifiaudiostreaming.scripting.AutomationIntake
import com.cuscus.wifiaudiostreaming.scripting.AutomationLauncher
import com.cuscus.wifiaudiostreaming.scripting.ScriptParams
import com.cuscus.wifiaudiostreaming.scripting.ResolvedServerParams
import com.cuscus.wifiaudiostreaming.scripting.ScriptActionType
import com.cuscus.wifiaudiostreaming.scripting.ScriptCommand
import com.cuscus.wifiaudiostreaming.scripting.ScriptExecutor
import kotlinx.coroutines.launch

private const val SPLASH_CHOREOGRAPHY_MS = 900L
private const val SPLASH_HANDOFF_MS = 160L

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private var pendingServerParams: ResolvedServerParams? = null
    private val pendingCommand = mutableStateOf<ScriptCommand?>(null)
    private val pendingConnectIp = mutableStateOf<String?>(null)
    private val pendingStartServer = mutableStateOf(false)
    private val pendingStopStreaming = mutableStateOf(false)
    private val pendingConnectLast = mutableStateOf(false)
    /** A paired server's tile, widget row or shortcut (V3Access): slot and name. */
    private val pendingConnectPair = mutableStateOf<AutomationGate.TrustedAction.ConnectPair?>(null)
    private val forceDonation = mutableStateOf(false)

    /**
     * A server start held back for confirmation: a key or QR pairing is set,
     * and some of the enabled protocols are not WFAS, so they would carry the
     * audio without either. [wfasOnly] is the same start with those protocols
     * switched off.
     */
    private class UnprotectedStart(
        val params: ResolvedServerParams,
        val wfasOnly: ResolvedServerParams,
        val protocols: List<String>,
        val bypassMic: Boolean = false
    )

    private val pendingUnprotectedStart = mutableStateOf<UnprotectedStart?>(null)

    @RequiresApi(Build.VERSION_CODES.O)
    private val mediaProjectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val params = pendingServerParams ?: viewModel.appSettings.value?.let {
                    ScriptExecutor.resolveServerParams(it, ScriptCommand(ScriptActionType.START_SERVER))
                }
                val intent = Intent(this, AudioCaptureService::class.java).apply {
                    action = AudioCaptureService.ACTION_START
                    putExtra(AudioCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(AudioCaptureService.EXTRA_DATA, result.data)

                    params?.let {
                        putExtra(AudioCaptureService.EXTRA_STREAM_INTERNAL, it.streamInternal)
                        putExtra(AudioCaptureService.EXTRA_STREAM_MIC, it.streamMic)
                        putExtra("sample_rate", it.sampleRate)
                        putExtra("channel_config", it.channelConfig)
                        putExtra("buffer_size", it.bufferSize)
                        putExtra(AudioCaptureService.EXTRA_IS_MULTICAST, it.isMulticast)
                        putExtra("streaming_port", it.streamingPort)
                        putExtra("network_interface", it.networkInterface)
                        putExtra("rtp_enabled", it.rtpEnabled)
                        putExtra("rtp_port", it.rtpPort)
                        putExtra("http_enabled", it.httpEnabled)
                        putExtra("http_port", it.httpPort)
                        putExtra("dlna_enabled", it.dlnaEnabled)
                        putExtra("dlna_port", it.dlnaPort)
                        putExtra("dlna_format", it.dlnaFormat)
                        putExtra("dlna_devices", it.dlnaDevices.toTypedArray())
                        putExtra("snapcast_enabled", it.snapcastEnabled)
                        putExtra("snapcast_port", it.snapcastPort)
                        putExtra("snapcast_control_port", it.snapcastControlPort)
                        putExtra("snapcast_codec", it.snapcastCodec)
                        putExtra("snapcast_chunk_ms", it.snapcastChunkMs)
                        putExtra("snapcast_buffer_ms", it.snapcastBufferMs)
                        putExtra("snapcast_stream_name", it.snapcastStreamName)
                        putExtra("mute_render", it.muteRender)
                        putExtra("server_persist", it.serverPersist)
                    }
                }
                startForegroundService(intent)
                NetworkManager.isServerStreaming = true
                viewModel.setIsStreaming(true)
            } else {
                viewModel.setIsStreaming(false)
                viewModel.updateStatus(getString(R.string.capture_permission_denied))
                // No start: the v3 settings an automation asked for it go too.
                Wfas3Android.clearServerOverride()
            }
            pendingServerParams = null
        }

    private var onMicPermissionGranted: (() -> Unit)? = null

    @RequiresApi(Build.VERSION_CODES.O)
    private val recordAudioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                onMicPermissionGranted?.invoke()
            } else {
                viewModel.updateStatus(getString(R.string.mic_permission_denied))
                Toast.makeText(this, getString(R.string.mic_permission_denied), Toast.LENGTH_LONG).show()
            }
            onMicPermissionGranted = null
        }

    // Set while the camera permission is asked for the WFAS v3 pairing scanner.
    private var v3ScanAfterPermission = false

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            val forV3 = v3ScanAfterPermission
            v3ScanAfterPermission = false
            if (isGranted) {
                if (forV3) Wfas3UiState.scanning.value = true else viewModel.openScanner()
            } else {
                Toast.makeText(this, R.string.qr_scan_permission_denied, Toast.LENGTH_LONG).show()
            }
        }

    /** The scanner of the v3 pairing dialog: same camera checks as the v2 one. */
    private fun requestV3Scan() {
        if (!QrCameraSupport.hasCamera(this)) {
            Wfas3UiState.noCamera.value = true
            return
        }
        if (QrCameraSupport.hasPermission(this)) {
            Wfas3UiState.scanning.value = true
        } else {
            v3ScanAfterPermission = true
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun requestQrScan() {
        if (!QrCameraSupport.hasCamera(this)) {
            viewModel.showNoCamera()
            return
        }
        if (QrCameraSupport.hasPermission(this)) {
            viewModel.openScanner()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    /**
     * The system draws the splash before any code of the app runs, from the
     * theme it has for the app. From Android 13 the app can change that theme
     * for the launches that follow: black and white when the app is in black
     * and white, the app's colours when the wallpaper colours are off, the
     * manifest theme (0) when they are on. Android 12
     * has no such call, so there the splash keeps the wallpaper colours;
     * before Android 12 it always has the app's colours.
     */
    private fun applySplashColours(dynamicColor: Boolean, monochrome: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val theme = when {
            monochrome -> R.style.Theme_WiFiAudioStreaming_Splash_Mono
            dynamicColor -> 0
            else -> R.style.Theme_WiFiAudioStreaming_Splash_App
        }
        runCatching { splashScreen.setSplashScreenTheme(theme) }
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                Toast.makeText(this, R.string.notification_permission_granted, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, R.string.notification_permission_denied, Toast.LENGTH_LONG).show()
            }
        }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        val splashStartedAt = SystemClock.uptimeMillis()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setKeepOnScreenCondition {
                SystemClock.uptimeMillis() - splashStartedAt < SPLASH_CHOREOGRAPHY_MS
            }
        }
        splashScreen.setOnExitAnimationListener { provider ->
            val finish = { runCatching { provider.remove() }.let { } }
            val root = runCatching { provider.view }.getOrNull()

            if (root == null) {
                finish()
            } else {
                runCatching {
                    ObjectAnimator.ofFloat(root, View.ALPHA, 1f, 0f).apply {
                        duration = SPLASH_HANDOFF_MS
                        interpolator = AccelerateInterpolator(1.6f)
                        addListener(object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) = finish()
                            override fun onAnimationCancel(animation: Animator) = finish()
                        })
                        start()
                    }
                }.onFailure { finish() }
            }
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        actionBar?.hide()

        NetworkManager.prewarmAudio()
        NetworkManager.startNetworkWatch(applicationContext)

        consumePairingIntent(intent)
        intakeExternalCommand(intent)

        setContent {
            val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
            // Android's animations turned off count as asking for calm motion.
            val systemCalm = remember {
                runCatching {
                    android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
                }.getOrDefault(false)
            }
            val calm = systemCalm || (appSettings?.calmMotion ?: false)
            // The next launch's splash follows the colour settings.
            val savedDynamicColor = appSettings?.dynamicColor
            val savedMonochrome = appSettings?.monochrome
            LaunchedEffect(savedDynamicColor, savedMonochrome) {
                if (savedDynamicColor != null && savedMonochrome != null) applySplashColours(savedDynamicColor, savedMonochrome)
            }
            val monochrome = appSettings?.monochrome ?: false
            WiFiAudioStreamingTheme(dynamicColor = appSettings?.dynamicColor ?: true, monochrome = monochrome, calm = calm) {

                val blackoutActive = BlackoutController.active.value
                val outlinedSkin = blackoutActive

                CompositionLocalProvider(
                    LocalHapticsEnabled provides (appSettings?.hapticsEnabled ?: true),
                    LocalOutlinedSkin provides outlinedSkin,
                    LocalCalmMotion provides calm,
                    LocalMonochrome provides monochrome,
                    LocalSystemCalmMotion provides systemCalm
                ) {
                MaterialTheme(
                    colorScheme = if (outlinedSkin) OutlinedSkin.colorScheme else MaterialTheme.colorScheme,
                    typography = MaterialTheme.typography,
                    shapes = MaterialTheme.shapes
                ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (appSettings == null) {
                        Box(modifier = Modifier.fillMaxSize())
                    } else {
                        Crossfade(
                            targetState = appSettings!!.onboardingCompleted,
                            label = "OnboardingTransition"
                        ) { isCompleted ->
                            if (isCompleted) {
                                val needsChangelog =
                                    appSettings!!.lastSeenChangelogVersion != Changelog.latest.version
                                var changelogDone by remember { mutableStateOf(false) }

                                if (needsChangelog && !changelogDone) {
                                    WhatsNewStandaloneScreen(
                                        onContinue = {
                                            changelogDone = true
                                            viewModel.markChangelogSeen()
                                        }
                                    )
                                    return@Crossfade
                                }

                                // The security notice comes after the welcome screen and the
                                // changelog; the app starts only once it is accepted.
                                var noticeAccepted by remember { mutableStateOf(SecurityNotice.accepted(applicationContext)) }
                                if (!noticeAccepted) {
                                    SecurityNoticeScreen(
                                        onAccept = {
                                            SecurityNotice.accept(applicationContext)
                                            noticeAccepted = true
                                        },
                                        onDismiss = { finishAndRemoveTask() }
                                    )
                                    return@Crossfade
                                }

                                MainAppContent()

                                var showNotificationPermissionDialog by remember { mutableStateOf(false) }

                                LaunchedEffect(Unit) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
                                        showNotificationPermissionDialog = true
                                    }
                                }

                                if (showNotificationPermissionDialog) {
                                    NotificationPermissionDialog(
                                        onConfirm = {
                                            showNotificationPermissionDialog = false
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        },
                                        onDismiss = {
                                            showNotificationPermissionDialog = false
                                        }
                                    )
                                }

                                var showDonation by remember { mutableStateOf(false) }
                                LaunchedEffect(Unit) {
                                    val store = SettingsDataStore(applicationContext)
                                    if (!store.donationSupported() &&
                                        store.isDonationQualified() &&
                                        System.currentTimeMillis() >= store.donationSnoozeUntil()
                                    ) {
                                        showDonation = true
                                    }
                                }
                                if (showDonation || forceDonation.value) {
                                    val close: () -> Unit = {
                                        showDonation = false
                                        forceDonation.value = false
                                    }
                                    ExpressiveDonationDialog(
                                        onSupport = {
                                            close()
                                            startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://ko-fi.com/marcomorosi"))
                                            )
                                            lifecycleScope.launch {
                                                SettingsDataStore(applicationContext).setDonationSupported(true)
                                            }
                                        },
                                        onSnooze30 = {
                                            close()
                                            lifecycleScope.launch {
                                                val s = SettingsDataStore(applicationContext)
                                                s.setDonationDismissCount(4)
                                                s.setDonationQualified(false)
                                                s.setDonationSnoozeUntil(System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000)
                                            }
                                        },
                                        onLater = {
                                            close()
                                            lifecycleScope.launch {
                                                val s = SettingsDataStore(applicationContext)
                                                val c = s.donationDismissCount() + 1
                                                s.setDonationDismissCount(c)
                                                s.setDonationQualified(false)
                                                s.setDonationSnoozeUntil(
                                                    System.currentTimeMillis() + s.donationBackoffDays(c) * 24 * 60 * 60 * 1000
                                                )
                                            }
                                        }
                                    )
                                }
                            } else {
                                OnboardingScreen(
                                    onOnboardingFinished = {
                                        viewModel.setOnboardingCompleted()
                                    },
                                    autoUpdateEnabled = appSettings?.autoUpdateCheckEnabled ?: true,
                                    onAutoUpdateChange = viewModel::setAutoUpdateCheckEnabled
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumePairingIntent(intent)
        intakeExternalCommand(intent)
    }

    /**
     * This Activity is exported and answers the `wifiaudio://` scheme, so what
     * arrives here is untrusted. Nothing reaches [executeScriptCommand] without
     * going through [AutomationGate]; the one exception is the internal bounce
     * from the receiver, which carries a single-use nonce instead of the token.
     */
    private fun intakeExternalCommand(intent: Intent?) {
        if (intent == null) return

        val handoffId = runCatching { intent.getStringExtra(AutomationGate.EXTRA_HANDOFF) }.getOrNull()
        if (handoffId != null) {
            intent.removeExtra(AutomationGate.EXTRA_HANDOFF)
            val trusted = AutomationGate.consumeHandoff(handoffId)
            // A command waiting behind a notice has now arrived (or expired).
            if (trusted is AutomationGate.TrustedAction.Command || trusted == null) {
                AutomationLauncher.clearPending(applicationContext)
            }
            when (trusted) {
                is AutomationGate.TrustedAction.Command -> pendingCommand.value = trusted.command
                is AutomationGate.TrustedAction.ConnectClient -> pendingConnectIp.value = trusted.ip
                AutomationGate.TrustedAction.StartServer -> pendingStartServer.value = true
                AutomationGate.TrustedAction.StopStreaming -> pendingStopStreaming.value = true
                AutomationGate.TrustedAction.ConnectLast -> pendingConnectLast.value = true
                is AutomationGate.TrustedAction.ConnectPair -> pendingConnectPair.value = trusted
                null -> Unit
            }
            return
        }

        val command = ScriptCommand.fromIntent(intent) ?: return
        // Consumed straight away: a rotation or a return from background must
        // not run the command again, nor retry the validation.
        intent.data = null
        intent.action = null
        lifecycleScope.launch {
            // The token, then what the command may carry for the protocol in use.
            AutomationIntake.admit(applicationContext, command)?.let { pendingCommand.value = it }
        }
    }

    /**
     * Plays the paired server a tile, a widget row or a shortcut asked for.
     * The pairing it names must still be there, with the same slot and the
     * same name, in the engine's own list: a slot taken by another pairing
     * does not count. A pairing paused as a precaution opens pairing again.
     * What the phone was streaming stops first, as for any connect command.
     */
    private fun connectPair(request: AutomationGate.TrustedAction.ConnectPair, v3On: Boolean, settings: AppSettings) {
        val app = applicationContext
        if (!v3On) {
            Toast.makeText(app, R.string.v3_access_off, Toast.LENGTH_LONG).show()
            return
        }
        lifecycleScope.launch {
            val ready = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val engine = Wfas3Android.ensure(app, settings)
                if (engine != null) Wfas3Android.refreshPairs()
                engine != null
            }
            if (!ready) {
                Toast.makeText(app, Wfas3Android.failureText(app), Toast.LENGTH_LONG).show()
                return@launch
            }
            val pair = Wfas3Android.pairs.value.firstOrNull {
                !it.guest && it.slot == request.slot && it.name.trim() == request.name.trim()
            }
            when {
                pair == null -> Toast.makeText(app, app.getString(R.string.v3_shortcut_gone_named, request.name.trim()), Toast.LENGTH_LONG).show()
                pair.suspect -> Wfas3UiState.openClientPair(pair)
                else -> {
                    if (NetworkManager.isStreamingCurrent.value || NetworkManager.isServerStreaming) ScriptExecutor.stop(this@MainActivity)
                    startClientChecked { viewModel.connectV3(pair.slot) }
                }
            }
        }
    }

    private fun consumePairingIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (viewModel.submitDeepLink(data.toString())) {
            intent.data = null
            intent.action = null
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    /**
     * [bypassMic]: the user chose "Bypass" on the microphone chip, believing
     * this Android captures system audio without the microphone permission.
     * It holds for this start only. Without the permission the phone's own
     * microphone cannot be sent, so that source is left out; if the capture
     * fails after all, the server stops with its usual error.
     */
    private fun requestServerStart(
        params: ResolvedServerParams,
        wfasOnly: ResolvedServerParams? = null,
        confirmed: Boolean = false,
        bypassMic: Boolean = false
    ) {
        if (!confirmed) {
            val security = viewModel.appSettings.value?.securityMode
            val unprotected = ScriptExecutor.unprotectedProtocols(params)
            if (SecurityMode.requiresKey(security) && unprotected.isNotEmpty()) {
                val stripped = wfasOnly ?: params.copy(
                    rtpEnabled = false,
                    httpEnabled = false,
                    dlnaEnabled = false,
                    snapcastEnabled = false
                )
                pendingUnprotectedStart.value = UnprotectedStart(params, stripped, unprotected, bypassMic)
                return
            }
        }

        if (bypassMic && params.streamInternal && !hasRecordAudioPermission()) {
            val noMic = params.copy(streamMic = false)
            pendingServerParams = noMic
            launchProjection()
            return
        }

        pendingServerParams = params

        if (params.streamInternal && !hasRecordAudioPermission()) {
            onMicPermissionGranted = { requestServerStart(params, confirmed = true) }
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        if (!params.streamInternal && params.streamMic) {
            // Microphone only: no screen capture is asked, so the microphone
            // permission must be granted before the service starts.
            if (!hasRecordAudioPermission()) {
                onMicPermissionGranted = { requestServerStart(params, confirmed = true) }
                recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                return
            }
            ScriptExecutor.startServerMicOnly(this, params)
            viewModel.setIsStreaming(true)
            pendingServerParams = null
            return
        }

        launchProjection()
    }

    private fun launchProjection() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
        } else {
            viewModel.updateStatus(getString(R.string.internal_audio_android_version_required))
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun startClientChecked(start: () -> Unit) {
        val needsMic = viewModel.appSettings.value?.sendClientMicrophone == true
        if (needsMic && !hasRecordAudioPermission()) {
            onMicPermissionGranted = start
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED || !needsMic
        ) {
            runCatching { start() }
                .onFailure { viewModel.updateStatus(getString(R.string.mic_permission_denied)) }
        }
    }

    /**
     * Runs a command that is already authorised. [external]: it came from
     * outside the app (deep link, broadcast), so what it cannot do is told
     * with a notice; from the Run button a toast is enough. Either way it is
     * checked against what the protocol in use accepts (ScriptPolicy).
     */
    @RequiresApi(Build.VERSION_CODES.O)
    private fun executeScriptCommand(command: ScriptCommand, external: Boolean) {
        val settings = viewModel.appSettings.value ?: return
        val checked = AutomationIntake.checked(this, settings, command, external) ?: return
        fun startServer() {
            ScriptExecutor.applyV3ServerOverride(settings, checked)
            requestServerStart(
                ScriptExecutor.resolveServerParams(settings, checked),
                wfasOnly = ScriptExecutor.resolveWfasOnlyParams(settings, checked)
            )
        }
        when (checked.action) {
            ScriptActionType.START_SERVER -> startServer()

            ScriptActionType.TOGGLE -> {
                if (NetworkManager.isStreamingCurrent.value) {
                    ScriptExecutor.stop(this)
                    viewModel.setIsStreaming(false)
                } else {
                    startServer()
                }
            }

            ScriptActionType.STOP -> {
                ScriptExecutor.stop(this)
                viewModel.setIsStreaming(false)
            }

            ScriptActionType.CONNECT ->
                lifecycleScope.launch { ScriptExecutor.connect(this@MainActivity, checked, external) }

            ScriptActionType.SET ->
                lifecycleScope.launch { ScriptExecutor.applySet(this@MainActivity, checked) }

            ScriptActionType.USB ->
                lifecycleScope.launch { ScriptExecutor.applyUsbAction(this@MainActivity, checked) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @Composable
    private fun MainAppContent() {
        val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
        val currentSettings = appSettings!!
        // A v2 server is joined only after the user has read what that means.
        var pendingV2 by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
        val v3On = Wfas3Settings.isV3(currentSettings)

        val showSettingsScreen = remember { mutableStateOf(false) }
        val showScriptingScreen = remember { mutableStateOf(false) }
        val scripts by viewModel.scripts.collectAsStateWithLifecycle()
        val automationToken by viewModel.automationToken.collectAsStateWithLifecycle()

        val isServer by viewModel.isServer.collectAsStateWithLifecycle()
        val isStreaming by viewModel.isStreaming.collectAsStateWithLifecycle()
        val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
        val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
        val isMulticastMode by viewModel.isMulticastMode.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val watchedIp by NetworkManager.localIpAddress.collectAsStateWithLifecycle()
        val localIp = watchedIp.ifEmpty { remember { NetworkManager.getLocalIpAddress(context) } }

        var hasMicPermission by remember { mutableStateOf(hasRecordAudioPermission()) }
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    hasMicPermission = hasRecordAudioPermission()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        ClientDiscoveryHandler()

        val protocolMismatch by viewModel.protocolMismatch.collectAsStateWithLifecycle()
        protocolMismatch?.let { mismatch ->
            ProtocolMismatchDialog(
                mismatch = mismatch,
                onUpdate = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.marcomorosi.eu/wifi-audio-streaming/download/")
                    )
                    runCatching { context.startActivity(intent) }
                    viewModel.clearProtocolMismatch()
                },
                onGithub = {
                    val updateUrl = if (mismatch.localVersion < mismatch.remoteVersion)
                        "https://github.com/marcomorosi06/WiFiAudioStreaming-Android/releases"
                    else
                        "https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/releases"
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updateUrl))
                    runCatching { context.startActivity(intent) }
                    viewModel.clearProtocolMismatch()
                },
                onDismiss = { viewModel.clearProtocolMismatch() }
            )
        }

        val unresponsiveServer by viewModel.unresponsiveServer.collectAsStateWithLifecycle()
        unresponsiveServer?.let { peerName ->
            UnresponsiveServerDialog(
                peerName = peerName,
                onUpdate = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.marcomorosi.eu/wifi-audio-streaming/download/")
                    )
                    runCatching { context.startActivity(intent) }
                    viewModel.clearUnresponsiveServer()
                },
                onDismiss = { viewModel.clearUnresponsiveServer() }
            )
        }

        LaunchedEffect(Unit) { viewModel.autoCheckForUpdates() }

        val checkingForUpdate by viewModel.checkingForUpdate.collectAsStateWithLifecycle()
        val updateBanner by viewModel.updateBanner.collectAsStateWithLifecycle()
        updateBanner?.let { info ->
            UpdateAvailableDialog(
                current = info.current,
                latest = info.latest,
                onOpenUrl = { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    viewModel.dismissUpdateBanner()
                },
                onDismiss = { viewModel.dismissUpdateBanner() }
            )
        }

        val versionAhead by viewModel.versionAhead.collectAsStateWithLifecycle()
        versionAhead?.let { ahead ->
            VersionAheadDialog(
                current = ahead.current,
                latest = ahead.latest,
                onDismiss = { viewModel.dismissVersionAhead() }
            )
        }

        val manualUpdateResult by viewModel.manualUpdateResult.collectAsStateWithLifecycle()
        manualUpdateResult?.let { res ->
            UpdateResultDialog(
                result = res,
                onUpdate = { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    viewModel.clearManualUpdateResult()
                },
                onDismiss = { viewModel.clearManualUpdateResult() }
            )
        }

        // No action is read from `intent.action` any more. This Activity is
        // exported, so that field is not evidence of anything. Tiles, widgets and
        // shortcuts come through CommandTrampolineActivity, which is not
        // exported, and what lands here is a single-use nonce.
        LaunchedEffect(pendingConnectIp.value) {
            pendingConnectIp.value?.let { ip ->
                pendingConnectIp.value = null
                if (v3On) {
                    viewModel.connectManualV3(ip) { addr ->
                        pendingV2 = addr to { startClientChecked { viewModel.startClientManually(addr) } }
                    }
                } else {
                    viewModel.startClientManually(ip)
                }
            }
        }

        LaunchedEffect(pendingStartServer.value) {
            if (pendingStartServer.value) {
                pendingStartServer.value = false
                startMediaProjectionRequest()
            }
        }

        LaunchedEffect(pendingStopStreaming.value) {
            if (pendingStopStreaming.value) {
                pendingStopStreaming.value = false
                if (isServer) {
                    val intentStop = Intent(context, AudioCaptureService::class.java).apply {
                        action = AudioCaptureService.ACTION_STOP
                    }
                    context.startService(intentStop)
                } else {
                    viewModel.stopStreaming()
                }
            }
        }

        // Tile without a fixed address: with WFAS v3, the paired server used
        // last; with v2 the app just opens, as before.
        LaunchedEffect(pendingConnectLast.value) {
            if (pendingConnectLast.value) {
                pendingConnectLast.value = false
                if (v3On) executeScriptCommand(
                    ScriptCommand(ScriptActionType.CONNECT, mapOf(ScriptParams.PAIR to ScriptParams.PAIR_LAST)),
                    external = false
                )
            }
        }

        // A paired server's tile, widget row or shortcut (connectPair).
        LaunchedEffect(pendingConnectPair.value) {
            val request = pendingConnectPair.value ?: return@LaunchedEffect
            pendingConnectPair.value = null
            // Clearing the key restarts this effect and cancels it: the work
            // runs on the Activity's scope, past this point.
            connectPair(request, v3On, currentSettings)
        }

        // The tiles, the widget and the shortcuts of WFAS v3 work from a
        // snapshot (V3Access): it follows the engine's pairings once they have
        // been read, the protocol, the server used last and the one playing.
        val accessPairs by Wfas3Android.pairs.collectAsStateWithLifecycle()
        val accessClient by Wfas3Android.clientState.collectAsStateWithLifecycle()
        var accessPairsRead by remember { mutableStateOf(false) }
        LaunchedEffect(v3On) {
            accessPairsRead = false
            if (v3On) {
                accessPairsRead = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val engine = Wfas3Android.ensure(context, currentSettings)
                    if (engine != null) Wfas3Android.refreshPairs()
                    engine != null
                }
            }
        }
        val playingPair = when (val c = accessClient) {
            is com.cuscus.wifiaudiostreaming.wfas3.Wfas3ClientState.Searching -> c.pair
            is com.cuscus.wifiaudiostreaming.wfas3.Wfas3ClientState.Connecting -> c.pair
            is com.cuscus.wifiaudiostreaming.wfas3.Wfas3ClientState.Connected -> c.pair
            is com.cuscus.wifiaudiostreaming.wfas3.Wfas3ClientState.Waiting -> c.pair
            else -> -1
        }
        LaunchedEffect(accessPairs, accessPairsRead, v3On, currentSettings.v3LastPair, playingPair, currentSettings.dynamicColor, currentSettings.monochrome) {
            V3Access.sync(
                context,
                pairs = if (accessPairsRead) accessPairs else null,
                v3On = v3On,
                lastPair = currentSettings.v3LastPair,
                playingPair = playingPair,
                dynamicColor = currentSettings.dynamicColor,
                monochrome = currentSettings.monochrome,
            )
        }

        LaunchedEffect(pendingCommand.value) {
            pendingCommand.value?.let { command ->
                executeScriptCommand(command, external = true)
                pendingCommand.value = null
                intent.data = null
                intent.action = null
            }
        }

        LaunchedEffect(isStreaming, isServer) {
            updateWidgetState(context, isStreaming, isServer)
        }

        LaunchedEffect(currentSettings.autoConnectEnabled) {
            val autoConnectIntent = Intent(context, AutoConnectService::class.java)
            if (currentSettings.autoConnectEnabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(autoConnectIntent)
                } else {
                    context.startService(autoConnectIntent)
                }
            } else {
                context.stopService(autoConnectIntent)
            }
        }

        BackHandler(enabled = showScriptingScreen.value) {
            showScriptingScreen.value = false
        }

        BackHandler(enabled = showSettingsScreen.value && !showScriptingScreen.value) {
            showSettingsScreen.value = false
        }

        val usbLinkState by viewModel.usbLinkState.collectAsStateWithLifecycle()
        LaunchedEffect(currentSettings.usbModeEnabled) {
            while (currentSettings.usbModeEnabled) {
                viewModel.refreshUsbLink()
                kotlinx.coroutines.delay(1500)
            }
        }

        ExpressiveHomeScreen(
            appSettings = currentSettings,
            isServer = isServer,
            isStreaming = isStreaming,
            connectionStatus = connectionStatus,
            discoveredDevices = discoveredDevices,
            isMulticastMode = isMulticastMode,
            localIp = localIp,
            onToggleMode = viewModel::toggleMode,
            onStartServer = {
                startMediaProjectionRequest()
            },
            onStartServerNoMic = {
                startMediaProjectionRequest(bypassMic = true)
            },
            onStopServer = {
                // Lo stato autorevole e' quello di NetworkManager, non il ruolo
                // mostrato dalla UI: se i due divergono va fermato comunque tutto,
                // altrimenti il servizio in foreground resta acceso a vuoto.
                if (NetworkManager.isServerStreaming || isServer) {
                    val intent = Intent(this, AudioCaptureService::class.java).apply {
                        action = AudioCaptureService.ACTION_STOP
                    }
                    startService(intent)
                }
                viewModel.stopStreaming()
            },
            onConnect = { serverInfo ->
                if (v3On) {
                    // With v3 on, every server in this list is a v2 one.
                    pendingV2 = serverInfo.hostname.ifBlank { serverInfo.ip } to {
                        startClientChecked { viewModel.startClient(serverInfo) }
                    }
                } else {
                    startClientChecked { viewModel.startClient(serverInfo) }
                }
            },
            onConnectManual = { ip ->
                if (v3On) {
                    startClientChecked {
                        viewModel.connectManualV3(ip) { addr ->
                            pendingV2 = addr to { startClientChecked { viewModel.startClientManually(addr) } }
                        }
                    }
                } else {
                    startClientChecked { viewModel.startClientManually(ip) }
                }
            },
            onRefresh = viewModel::clearDiscoveredDevices,
            onMulticastModeChange = viewModel::setMulticastMode,
            onStreamInternalChange = viewModel::setStreamInternal,
            onStreamMicChange = { enabled ->
                if (enabled) {
                    if (hasRecordAudioPermission()) {
                        viewModel.setStreamMic(true)
                    } else {
                        onMicPermissionGranted = { viewModel.setStreamMic(true) }
                        recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                } else {
                    viewModel.setStreamMic(false)
                }
            },
            onSampleRateChange = viewModel::setSampleRate,
            onChannelConfigChange = viewModel::setChannelConfig,
            onBufferSizeChange = viewModel::setBufferSize,
            onSendClientMicrophoneChange = { enabled ->
                if (enabled) {
                    if (hasRecordAudioPermission()) {
                        viewModel.setSendClientMicrophone(true)
                    } else {
                        onMicPermissionGranted = { viewModel.setSendClientMicrophone(true) }
                        recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                } else {
                    viewModel.setSendClientMicrophone(false)
                }
            },
            onOpenSettings = { showSettingsScreen.value = true },
            onNetworkInterfaceChange = viewModel::setNetworkInterface,
            onServerProtocolsChange = viewModel::setServerProtocols,
            onHttpSettingsChange = viewModel::setHttpSettings,
            onToggleAutoConnectIp = viewModel::toggleAutoConnectIp,
            onSecurityChange = viewModel::setSecurity,
            onEncryptionChange = viewModel::setEncryption,
            hasMicPermission = hasMicPermission,
            onNoiseReductionChange = viewModel::setNoiseReduction,
            usbLinkState = usbLinkState,
            onUsbModeChange = viewModel::setUsbMode,
            onOpenUsbTetherSettings = viewModel::openUsbTetherSettings,
            onActivateWfas = { viewModel.setWfasMode(WfasPolicy.MODE_OFF_ON_USB) },
            onScanQr = { requestQrScan() },
            onGenerateInvite = { multicast -> viewModel.generateInvite(localIp, multicast) },
            v3ServerContent = {
                Wfas3ServerCard(currentSettings, isMulticastMode, isStreaming = false, onChange = viewModel::setV3Server, onMulticastChange = viewModel::setMulticastMode)
            },
            v3LiveServerContent = {
                Wfas3ServerCard(currentSettings, isMulticastMode, isStreaming = true, onChange = viewModel::setV3Server)
            },
            v3ClientContent = {
                Wfas3ServersSection(
                    appSettings = currentSettings,
                    onConnect = { slot -> startClientChecked { viewModel.connectV3(slot) } },
                    onDisconnect = { viewModel.stopStreaming() }
                )
            }
        )

        QrPairingHost(localIp = localIp)

        if (v3On) Wfas3Host(appSettings = currentSettings, onRequestScan = { requestV3Scan() })
        pendingV2?.let { (name, go) ->
            V2ConnectWarningDialog(
                name = name,
                onCancel = { pendingV2 = null },
                onConnect = { pendingV2 = null; go() }
            )
        }

        ExpressiveSettingsScreen(
            isVisible = showSettingsScreen.value,
            appSettings = currentSettings,
            onStreamInternalChange = viewModel::setStreamInternal,
            onStreamMicChange = viewModel::setStreamMic,
            onSampleRateChange = viewModel::setSampleRate,
            onChannelConfigChange = viewModel::setChannelConfig,
            onBufferSizeChange = viewModel::setBufferSize,
            onAdvancedAudioChange = viewModel::setAdvancedAudio,
            onSecurityChange = viewModel::setSecurity,
            onStreamingPortChange = viewModel::setStreamingPort,
            onMicPortChange = viewModel::setMicPort,
            onClose = { showSettingsScreen.value = false },
            onShowOnboarding = {
                showSettingsScreen.value = false
                viewModel.resetOnboarding()
            },
            onNetworkInterfaceChange = viewModel::setNetworkInterface,
            onServerProtocolsChange = viewModel::setServerProtocols,
            onHttpSettingsChange = viewModel::setHttpSettings,
            onClientTileIpChange = viewModel::setClientTileIp,
            onAutoConnectEnabledChange = viewModel::setAutoConnectEnabled,
            onSaveAutoConnectList = viewModel::saveAutoConnectList,
            onMuteRenderChange = viewModel::setMuteRender,
            onServerPersistChange = viewModel::setServerPersist,
            onConnectionSoundChange = viewModel::setConnectionSoundEnabled,
            onDisconnectionSoundChange = viewModel::setDisconnectionSoundEnabled,
            onHapticsChange = viewModel::setHapticsEnabled,
            onDynamicColorChange = viewModel::setDynamicColor,
            onMonochromeChange = viewModel::setMonochrome,
            onCalmMotionChange = viewModel::setCalmMotion,
            onBackgroundSpectrumChange = viewModel::setBackgroundSpectrumSettings,
            onBlackoutOutlinedChange = viewModel::setBlackoutOutlinedUi,
            protocolContent = {
                Wfas3ProtocolSettings(
                    appSettings = currentSettings,
                    onProtocol = viewModel::setWfasProtocol,
                    onDeviceName = viewModel::setV3DeviceName
                )
            },
            onDeveloperModeChange = viewModel::setDeveloperMode,
            onNoiseReductionChange = viewModel::setNoiseReduction,
            onShowDonation = {
                showSettingsScreen.value = false
                lifecycleScope.launch {
                    SettingsDataStore(applicationContext).resetDonationPrompt()
                    forceDonation.value = true
                }
            },
            onOpenScripting = { showScriptingScreen.value = true },
            onAutoUpdateCheckChange = viewModel::setAutoUpdateCheckEnabled,
            onCheckForUpdates = viewModel::checkForUpdatesManual,
            checkingForUpdate = checkingForUpdate,
            usbLinkState = usbLinkState,
            onUsbModeChange = viewModel::setUsbMode,
            onUsbLatencyChange = viewModel::setUsbLatency,
            onOpenUsbTetherSettings = viewModel::openUsbTetherSettings,
            onWfasModeChange = viewModel::setWfasMode,
            pageBackEnabled = !showScriptingScreen.value
        )

        val v3PairsForScripts by Wfas3Android.pairs.collectAsStateWithLifecycle()
        // The pairings are read when the screen opens: the engine may not be up yet.
        LaunchedEffect(showScriptingScreen.value, v3On) {
            if (showScriptingScreen.value && v3On) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    Wfas3Android.ensure(context, currentSettings)
                    Wfas3Android.refreshPairs()
                }
            }
        }
        ScriptingScreen(
            isVisible = showScriptingScreen.value,
            scripts = scripts,
            automationEnabled = currentSettings.automationEnabled,
            automationToken = automationToken,
            onClose = { showScriptingScreen.value = false },
            onSaveScript = viewModel::saveScript,
            onDeleteScript = viewModel::deleteScript,
            onAutomationEnabledChange = viewModel::setAutomationEnabled,
            onRegenerateToken = viewModel::regenerateAutomationToken,
            onRunCommand = { command -> executeScriptCommand(command, external = false) },
            v3 = v3On,
            // Paused pairings are left out: a command naming one would only be refused.
            pairNames = v3PairsForScripts.filterNot { it.suspect }
                .map { com.cuscus.wifiaudiostreaming.scripting.V3Target.displayName(it) }
                .distinct()
        )

        DisposableEffect(Unit) {
            NetworkManager.keyPromptEnabled = true
            onDispose { NetworkManager.keyPromptEnabled = false }
        }
        val keyRequest by NetworkManager.pendingKeyRequest.collectAsStateWithLifecycle()
        keyRequest?.let { wrong ->
            ExpressiveKeyRequestDialog(
                wrong = wrong,
                onSubmit = { key -> NetworkManager.submitKey(key) },
                onCancel = { NetworkManager.submitKey(null) }
            )
        }

        DisposableEffect(Unit) {
            NetworkManager.authPromptEnabled = true
            onDispose { NetworkManager.authPromptEnabled = false }
        }
        val authRequest by NetworkManager.pendingAuthRequest.collectAsStateWithLifecycle()
        authRequest?.let { peer ->
            ExpressiveAuthRequestDialog(
                peer = peer,
                onAllow = { NetworkManager.submitAuth(true) },
                onDeny = { NetworkManager.submitAuth(false) }
            )
        }

        pendingUnprotectedStart.value?.let { pending ->
            ExpressiveUnprotectedProtocolsDialog(
                protocols = pending.protocols,
                // Without WFAS on any link, switching the rest off leaves the
                // server with nothing to stream, so that choice is not offered.
                onWfasOnly = if (WfasPolicy.enabledAnywhere()) {
                    {
                        pendingUnprotectedStart.value = null
                        lifecycleScope.launch {
                            SettingsDataStore(applicationContext).disableNonWfasProtocols()
                            requestServerStart(pending.wfasOnly, confirmed = true, bypassMic = pending.bypassMic)
                        }
                    }
                } else {
                    null
                },
                onContinue = {
                    pendingUnprotectedStart.value = null
                    requestServerStart(pending.params, confirmed = true, bypassMic = pending.bypassMic)
                },
                onCancel = { pendingUnprotectedStart.value = null }
            )
        }

        BlackoutOverlay(outlinedUi = currentSettings.blackoutOutlinedUi)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @Composable
    private fun QrPairingHost(localIp: String) {
        val invite by viewModel.qrInvite.collectAsStateWithLifecycle()
        val pendingPairing by viewModel.pendingPairing.collectAsStateWithLifecycle()
        val pairingError by viewModel.pairingError.collectAsStateWithLifecycle()
        val epochMismatch by viewModel.epochMismatch.collectAsStateWithLifecycle()
        val scannerVisible by viewModel.scannerVisible.collectAsStateWithLifecycle()
        val noCameraVisible by viewModel.noCameraVisible.collectAsStateWithLifecycle()
        val unicastPeerConnected by NetworkManager.unicastPeerConnected.collectAsStateWithLifecycle()
        val haptics = rememberAppHaptics()

        LaunchedEffect(unicastPeerConnected, invite?.multicast) {
            if (unicastPeerConnected && invite?.multicast == false) {
                haptics.confirm()
                viewModel.dismissQrInvite()
            }
        }

        BackHandler(enabled = scannerVisible) {
            viewModel.closeScanner()
        }

        var handoffActive by remember { mutableStateOf(false) }

        if (scannerVisible) {
            QrScannerScreen(
                onScanned = { raw ->
                    handoffActive = true
                    startClientChecked { viewModel.submitScannedCode(raw) }
                },
                onClose = { viewModel.closeScanner() }
            )
        }

        if (handoffActive && !scannerVisible) {
            QrScanHandoff(onFinished = { handoffActive = false })
        }

        invite?.let { current ->
            QrInviteSheet(
                invite = current,
                onRegenerate = { viewModel.generateInvite(localIp, current.multicast) },
                onRegenerateGroupKey = if (current.multicast) {
                    { viewModel.regenerateGroupKey(localIp) }
                } else {
                    null
                },
                onDismiss = { viewModel.dismissQrInvite() }
            )
        }

        // An invite link is a WFAS v2 one: with v3 on, the same notice as for any
        // v2 server comes before the connection.
        var inviteV2Notice by remember { mutableStateOf(false) }
        pendingPairing?.let { payload ->
            if (inviteV2Notice) {
                V2ConnectWarningDialog(
                    name = NetAddr.display(payload.ip),
                    onCancel = { inviteV2Notice = false; viewModel.dismissPendingPairing() },
                    onConnect = { inviteV2Notice = false; startClientChecked { viewModel.confirmPendingPairing() } }
                )
            } else QrDeepLinkConfirmDialog(
                payload = payload,
                serverRunning = viewModel.serverRunning,
                onConnect = {
                    val v3 = viewModel.appSettings.value?.let { Wfas3Settings.isV3(it) } == true
                    if (v3) inviteV2Notice = true
                    else startClientChecked { viewModel.confirmPendingPairing() }
                },
                onDismiss = { viewModel.dismissPendingPairing() },
                micOn = viewModel.appSettings.value?.sendClientMicrophone == true
            )
        }

        when (pairingError) {
            MainViewModel.PairingError.INVALID -> QrInvalidDialog(
                onRetry = {
                    viewModel.clearPairingError()
                    requestQrScan()
                },
                onDismiss = { viewModel.clearPairingError() }
            )

            MainViewModel.PairingError.EXPIRED -> QrExpiredDialog(
                onRegenerate = {
                    viewModel.clearPairingError()
                    requestQrScan()
                },
                onDismiss = { viewModel.clearPairingError() }
            )

            MainViewModel.PairingError.SELF -> QrSelfPairingDialog(
                onDismiss = { viewModel.clearPairingError() }
            )

            null -> Unit
        }

        if (epochMismatch) {
            QrEpochMismatchDialog(onDismiss = { viewModel.clearEpochMismatch() })
        }

        val inviteRejected by viewModel.inviteRejected.collectAsStateWithLifecycle()
        if (inviteRejected) {
            QrInviteRejectedDialog(
                onRescan = {
                    viewModel.clearInviteRejected()
                    requestQrScan()
                },
                onDismiss = { viewModel.clearInviteRejected() }
            )
        }

        if (noCameraVisible) {
            QrNoCameraDialog(
                onManual = { viewModel.dismissNoCamera() },
                onDismiss = { viewModel.dismissNoCamera() }
            )
        }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    // ## NUOVO: HELPER PER CONTROLLARE IL PERMESSO DELLE NOTIFICHE ##
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun hasNotificationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun startMediaProjectionRequest(bypassMic: Boolean = false) {
        val settings = viewModel.appSettings.value ?: return
        val userMulticast = viewModel.isMulticastMode.value
        // The user's own choice only: whether the other protocols force the
        // group is decided once, in resolveServerParams (ServerDelivery). Passing
        // it forced from here put WFAS v3 on multicast with the browser stream on.
        val command = ScriptCommand(
            ScriptActionType.START_SERVER,
            mapOf("multicast" to userMulticast.toString())
        )
        requestServerStart(
            ScriptExecutor.resolveServerParams(settings, command),
            wfasOnly = ScriptExecutor.resolveWfasOnlyParams(settings, command),
            bypassMic = bypassMic
        )
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (NetworkManager.isServerStreaming) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    NetworkManager.serverVolume.value = (NetworkManager.serverVolume.value + 0.1f).coerceAtMost(2.0f)
                    return true // Consuma l'evento: impedisce al sistema di alzare il suo audio!
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    NetworkManager.serverVolume.value = (NetworkManager.serverVolume.value - 0.1f).coerceAtLeast(0.0f)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (NetworkManager.isServerStreaming &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            return true // Consuma l'evento: previene il classico "BEEP" di sistema al rilascio del tasto
        }
        return super.onKeyUp(keyCode, event)
    }
}

@Composable
fun ClientDiscoveryHandler() {
    val viewModel: MainViewModel = viewModel()
    val isServer by viewModel.isServer.collectAsStateWithLifecycle()
    val isStreaming by viewModel.isStreaming.collectAsStateWithLifecycle()
    val networkRevision by NetworkManager.networkRevision.collectAsStateWithLifecycle()

    LaunchedEffect(isServer, networkRevision, isStreaming) {
        if (NetworkManager.autoConnectOwnsListening) return@LaunchedEffect
        if (isServer) {
            NetworkManager.stopListeningForDevices()
        } else if (!isStreaming) {
            viewModel.restartListening()
        }
    }
}


@Composable
fun ProtocolMismatchDialog(
    mismatch: ProtocolMismatch,
    onUpdate: () -> Unit,
    onGithub: () -> Unit,
    onDismiss: () -> Unit
) {
    val bodyRes = when {
        mismatch.localIsOutdated -> R.string.protocol_incompatible_body_local
        mismatch.remoteRole == PeerRole.SENDER -> R.string.protocol_incompatible_body_sender
        else -> R.string.protocol_incompatible_body_receiver
    }

    ExpressiveVersionDialog(
        icon = Icons.Outlined.SyncProblem,
        accent = MaterialTheme.colorScheme.error,
        title = stringResource(
            if (mismatch.localIsOutdated) R.string.protocol_incompatible_title_local
            else R.string.protocol_incompatible_title
        ),
        body = stringResource(bodyRes, mismatch.localVersion, mismatch.remoteVersion),
        fromVersion = "v${mismatch.localVersion}",
        toVersion = "v${mismatch.remoteVersion}",
        confirmLabel = stringResource(R.string.protocol_incompatible_website),
        dismissLabel = stringResource(R.string.close),
        onConfirm = onUpdate,
        secondaryLabel = stringResource(R.string.protocol_incompatible_github),
        secondaryIcon = Icons.Outlined.Code,
        onSecondary = onGithub,
        onDismiss = onDismiss
    )
}

@Composable
fun UnresponsiveServerDialog(
    peerName: String,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    ExpressiveVersionDialog(
        icon = Icons.Outlined.SyncProblem,
        accent = MaterialTheme.colorScheme.error,
        title = stringResource(R.string.server_silent_title),
        body = stringResource(R.string.server_silent_body, peerName),
        fromVersion = null,
        toVersion = null,
        confirmLabel = stringResource(R.string.protocol_incompatible_website),
        dismissLabel = stringResource(R.string.close),
        onConfirm = onUpdate,
        onDismiss = onDismiss
    )
}

@Composable
fun NotificationPermissionDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    ExpressiveVersionDialog(
        icon = Icons.Outlined.NotificationsActive,
        accent = MaterialTheme.colorScheme.tertiary,
        title = stringResource(R.string.notification_permission_title),
        body = stringResource(R.string.notification_permission_description),
        fromVersion = null,
        toVersion = null,
        confirmLabel = stringResource(R.string.grant_permission_button),
        dismissLabel = stringResource(R.string.later_button),
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}
