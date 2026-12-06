/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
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

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import com.cuscus.wifiaudiostreaming.MainActivity
import com.cuscus.wifiaudiostreaming.NetworkManager
import com.cuscus.wifiaudiostreaming.NotificationCenter
import com.cuscus.wifiaudiostreaming.R
import com.cuscus.wifiaudiostreaming.Wfas3Settings
import com.cuscus.wifiaudiostreaming.data.AppSettings
import com.cuscus.wifiaudiostreaming.data.SettingsDataStore
import kotlinx.coroutines.flow.first

/**
 * The one way in for commands, from outside the app and from inside.
 *
 * Outside (a wifiaudio:// URI, a broadcast): the token first
 * ([AutomationGate]), then what the command may carry ([ScriptPolicy]).
 * Inside (the Run button of a saved script): the policy only, so a saved v2
 * script run with v3 on says why it does not run, instead of half running.
 */
object AutomationIntake {

    /** The command without its token when it may run; null, with a notice, when not. */
    suspend fun admit(context: Context, command: ScriptCommand): ScriptCommand? {
        val settings = SettingsDataStore(context.applicationContext).settingsFlow.first()
        return admit(context, settings, command)
    }

    suspend fun admit(context: Context, settings: AppSettings, command: ScriptCommand): ScriptCommand? {
        if (!AutomationGate.authorize(context, settings, command)) return null
        // The token has done its job: it must not travel any further.
        return checked(context, settings, command.withToken(null), external = true)
    }

    /** The policy alone: for commands that are already ours. */
    fun checked(context: Context, settings: AppSettings, command: ScriptCommand, external: Boolean): ScriptCommand? {
        val generation = if (Wfas3Settings.isV3(settings)) ScriptPolicy.Generation.V3 else ScriptPolicy.Generation.V2
        val result = ScriptPolicy.check(command, generation)
        if (result == ScriptPolicy.Result.Allowed) return command
        AutomationNotices.refused(context, describe(context, result), external)
        return null
    }

    fun describe(context: Context, result: ScriptPolicy.Result): String {
        fun keys(k: List<String>) = k.joinToString(", ")
        return when (result) {
            is ScriptPolicy.Result.NeedsV2 -> context.getString(R.string.automation_refused_needs_v2, keys(result.keys))
            is ScriptPolicy.Result.NeedsV3 -> context.getString(R.string.automation_refused_needs_v3, keys(result.keys))
            is ScriptPolicy.Result.Unknown -> context.getString(R.string.automation_refused_unknown, keys(result.keys))
            is ScriptPolicy.Result.BadValues -> context.getString(R.string.automation_refused_bad_values, keys(result.keys))
            ScriptPolicy.Result.Allowed -> ""
        }
    }
}

/**
 * Telling the user what an automation did not do, and why.
 *
 * From outside the app a notice is the only way to be seen; from inside, the
 * status line and a short toast are enough. Notices name parameters and
 * paired devices, never values or keys, and show only their title on the
 * lock screen.
 */
object AutomationNotices {

    private const val MIN_INTERVAL_MS = 3_000L
    private val lock = Any()
    private var lastText = ""
    private var lastAt = 0L

    fun refused(context: Context, text: String, external: Boolean) {
        val app = context.applicationContext
        NetworkManager.connectionStatus.value = text
        if (!external) {
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, text, Toast.LENGTH_LONG).show() }
            return
        }
        // A loop in an automation app must not turn into a stream of notices.
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            if (text == lastText && now - lastAt < MIN_INTERVAL_MS) return
            lastText = text
            lastAt = now
        }
        runCatching {
            NotificationCenter.ensureChannels(app)
            NotificationCenter.post(
                app,
                NotificationCenter.ID_AUTOMATION_REFUSED,
                NotificationCenter.automationRefusedNotification(app, text)
            )
        }
    }
}

/**
 * Bringing an authorised command to the app on screen.
 *
 * Capturing audio needs the screen capture consent or the microphone, and
 * Android lets an app use either only while it is in front; a connection
 * starts a foreground service, which a broadcast in the background may not do
 * either. So these commands run in MainActivity. Android also stops an app in
 * the background from opening its own screen, silently: then a notice says
 * what is waiting, and one tap carries it on. Either way only a single-use,
 * expiring nonce travels; the command stays in memory.
 */
object AutomationLauncher {

    @Volatile private var lastPending: String? = null

    fun bringForward(context: Context, action: AutomationGate.TrustedAction, waitingText: String) {
        val app = context.applicationContext
        if (canOpenScreen(app)) {
            val id = AutomationGate.issueHandoff(action)
            val intent = Intent(app, MainActivity::class.java).apply {
                putExtra(AutomationGate.EXTRA_HANDOFF, id)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            if (runCatching { app.startActivity(intent) }.isSuccess) return
            AutomationGate.revokeHandoff(id)
        }
        val id = AutomationGate.issueHandoff(action, AutomationGate.PENDING_HANDOFF_TTL_MS)
        // Only the newest waiting command can be carried on.
        AutomationGate.revokeHandoff(lastPending)
        lastPending = id
        NetworkManager.connectionStatus.value = waitingText
        runCatching {
            NotificationCenter.ensureChannels(app)
            NotificationCenter.post(
                app,
                NotificationCenter.ID_AUTOMATION_PENDING,
                NotificationCenter.automationPendingNotification(app, waitingText, id)
            )
        }
    }

    /** The waiting notice, once its command has run or was replaced. */
    fun clearPending(context: Context) {
        lastPending = null
        NotificationCenter.cancel(context.applicationContext, NotificationCenter.ID_AUTOMATION_PENDING)
    }

    /**
     * Whether Android lets this app open its own screen now. Before Android
     * 10 it always may; after, only while one of its windows is visible or
     * with the "display over other apps" permission.
     */
    private fun canOpenScreen(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        if (runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)) return true
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
    }
}
