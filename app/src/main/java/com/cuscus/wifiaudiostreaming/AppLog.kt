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

package com.cuscus.wifiaudiostreaming

import android.content.Context
import android.util.Log
import com.cuscus.wifiaudiostreaming.wfas3.Wfas3Trace

/*
 * The app's only way into logcat. Off by default, in debug and release
 * builds alike: Settings > About > Developer > "Write logs to logcat" turns
 * it on. While it is off nothing reaches logcat - no message is even built
 * where the call site passes a lambda - and the WFAS v3 trace has no sink.
 *
 * The switch lives in its own small preferences file (read once when the
 * process starts, in WfasApp) rather than in the DataStore of the settings,
 * so every process and every service knows it before its first line, with
 * no wait. Logs are in English; they never carry keys, codes or PINs.
 */
object AppLog {

    private const val PREFS = "app_log"
    private const val KEY = "logcat"
    private const val V3_TAG = "WFAS3"

    @Volatile
    var enabled: Boolean = false
        private set

    /** Reads the switch; called by WfasApp before anything else runs. */
    fun init(context: Context) {
        apply(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false))
    }

    /** The settings' switch. */
    fun setEnabled(context: Context, on: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        apply(on)
    }

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    private fun apply(on: Boolean) {
        enabled = on
        Wfas3Trace.sink = if (on) { line -> Log.i(V3_TAG, line) } else null
    }

    fun v(tag: String, msg: String) { if (enabled) Log.v(tag, msg) }
    fun d(tag: String, msg: String) { if (enabled) Log.d(tag, msg) }
    fun i(tag: String, msg: String) { if (enabled) Log.i(tag, msg) }
    fun w(tag: String, msg: String) { if (enabled) Log.w(tag, msg) }
    fun w(tag: String, msg: String, tr: Throwable?) { if (enabled) Log.w(tag, msg, tr) }
    fun w(tag: String, tr: Throwable?) { if (enabled) Log.w(tag, tr) }
    fun e(tag: String, msg: String) { if (enabled) Log.e(tag, msg) }
    fun e(tag: String, msg: String, tr: Throwable?) { if (enabled) Log.e(tag, msg, tr) }
    fun d(tag: String, msg: String, tr: Throwable?) { if (enabled) Log.d(tag, msg, tr) }
    fun i(tag: String, msg: String, tr: Throwable?) { if (enabled) Log.i(tag, msg, tr) }

    /** For messages that cost something to build: the lambda runs only while logging is on. */
    inline fun d(tag: String, msg: () -> String) { if (enabled) Log.d(tag, msg()) }
}

/** The application: sets the logging switch before any activity, service or receiver runs. */
class WfasApp : android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
    }
}
