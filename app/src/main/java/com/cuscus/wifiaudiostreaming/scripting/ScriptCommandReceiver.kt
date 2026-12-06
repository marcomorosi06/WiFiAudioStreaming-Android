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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cuscus.wifiaudiostreaming.NetworkManager
import com.cuscus.wifiaudiostreaming.R
import com.cuscus.wifiaudiostreaming.data.AppSettings
import com.cuscus.wifiaudiostreaming.data.SettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The only broadcast entry point for commands. It has to be `exported` for
 * Tasker, MacroDroid and `adb shell am broadcast` to reach it, so nothing is
 * dispatched until [AutomationIntake] has validated the token and what the
 * command carries.
 *
 * Settings, USB and stop run here. Starting a server and connecting need the
 * app in front (screen capture consent, microphone, foreground services), so
 * they go to MainActivity through [AutomationLauncher], for WFAS v3 and v2
 * alike.
 */
class ScriptCommandReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val command = ScriptCommand.fromIntent(intent) ?: return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = SettingsDataStore(appContext)
                val settings = store.settingsFlow.first()
                val admitted = AutomationIntake.admit(appContext, settings, command) ?: return@launch
                dispatch(appContext, store, settings, admitted)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun dispatch(
        context: Context,
        store: SettingsDataStore,
        settings: AppSettings,
        command: ScriptCommand
    ) {
        when (command.action) {
            ScriptActionType.STOP -> stopStreaming(context)

            ScriptActionType.SET -> ScriptExecutor.applySet(context, command)

            ScriptActionType.USB -> ScriptExecutor.applyUsbAction(context, command)

            ScriptActionType.CONNECT -> AutomationLauncher.bringForward(
                context,
                AutomationGate.TrustedAction.Command(command),
                context.getString(R.string.automation_pending_connect)
            )

            ScriptActionType.TOGGLE -> {
                if (NetworkManager.isStreamingCurrent.value) stopStreaming(context)
                else startServer(context, store, settings, command)
            }

            ScriptActionType.START_SERVER -> startServer(context, store, settings, command)
        }
    }

    // Stopping touches AudioTrack and services, so it stays on the main thread,
    // as it was when it ran directly inside onReceive.
    private suspend fun stopStreaming(context: Context) = withContext(Dispatchers.Main) {
        ScriptExecutor.stop(context)
    }

    private suspend fun startServer(
        context: Context,
        store: SettingsDataStore,
        settings: AppSettings,
        command: ScriptCommand
    ) {
        // WFAS v2 only: a v3 command cannot carry a key (ScriptPolicy).
        ScriptExecutor.persistSecurityIfPresent(store, settings, command)
        ScriptExecutor.applyLinkOverrides(settings, command, context)
        // Internal audio needs the screen capture consent and the microphone
        // needs the app in front: both start from MainActivity. The command
        // travels as a single-use nonce, never as a URI with its token.
        AutomationLauncher.bringForward(
            context,
            AutomationGate.TrustedAction.Command(command),
            context.getString(R.string.automation_pending_server)
        )
    }
}
