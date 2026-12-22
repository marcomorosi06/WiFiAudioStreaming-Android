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

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager

/**
 * Keeps the CPU running and the Wi-Fi radio out of power save while one
 * session streams. In power save the packets reach the phone in bursts, heard
 * as short cuts as soon as the screen goes off.
 *
 * One instance per session, never shared: a session that ends late cannot
 * release the locks of the one that replaced it.
 *
 * From Android 14 the system treats the high performance lock as a low latency
 * one, which acts only with the screen on and the app in front. There the wake
 * lock still helps, but the radio may go back to power save.
 */
internal class StreamingLocks(context: Context, private val tag: String) {

    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val expire = Runnable { release() }

    private var wake: PowerManager.WakeLock? = null
    private var wifi: List<WifiManager.WifiLock> = emptyList()

    @Volatile
    var held = false
        private set

    /** Does nothing when already held. With [maxMs] above 0 everything is released after that time. */
    @SuppressLint("WakelockTimeout")
    @Synchronized
    fun hold(maxMs: Long = 0L) {
        if (held) return
        held = true
        wake = runCatching {
            val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WiFiAudioStreaming::$tag").apply {
                setReferenceCounted(false)
                if (maxMs > 0L) acquire(maxMs) else acquire()
            }
        }.onFailure { AppLog.w(TAG, "$tag: wake lock not taken", it) }.getOrNull()

        val modes = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(WifiManager.WIFI_MODE_FULL_LOW_LATENCY)
            // The one that still acts with the screen off, up to Android 13.
            @Suppress("DEPRECATION")
            add(WifiManager.WIFI_MODE_FULL_HIGH_PERF)
        }
        wifi = modes.mapNotNull { mode ->
            runCatching {
                val wm = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
                wm.createWifiLock(mode, "WiFiAudioStreaming::$tag-$mode").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.onFailure { AppLog.w(TAG, "$tag: Wi-Fi lock $mode not taken", it) }.getOrNull()
        }
        if (maxMs > 0L) handler.postDelayed(expire, maxMs)
        AppLog.d(TAG, "$tag: held")
    }

    /** Safe to call at any time, also more than once. */
    @Synchronized
    fun release() {
        handler.removeCallbacks(expire)
        if (!held) return
        held = false
        wifi.forEach { lock -> runCatching { if (lock.isHeld) lock.release() } }
        wifi = emptyList()
        runCatching { wake?.let { if (it.isHeld) it.release() } }
        wake = null
        AppLog.d(TAG, "$tag: released")
    }

    private companion object {
        const val TAG = "STREAM-LOCKS"
    }
}
