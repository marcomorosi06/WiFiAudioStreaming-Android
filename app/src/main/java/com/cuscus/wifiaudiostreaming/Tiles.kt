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
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.datastore.preferences.core.stringPreferencesKey
import com.cuscus.wifiaudiostreaming.data.settingsDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

abstract class BaseStreamingTileService : TileService() {

    protected fun isAppStreaming(): Boolean {
        val prefs = getSharedPreferences("TileState", Context.MODE_PRIVATE)
        return prefs.getBoolean("is_streaming", false)
    }

    protected fun isAppServer(): Boolean {
        val prefs = getSharedPreferences("TileState", Context.MODE_PRIVATE)
        return prefs.getBoolean("is_server", false)
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    protected fun startActivitySafely(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

class ServerTileService : BaseStreamingTileService() {

    override fun onStartListening() {
        val active = isAppStreaming() && isAppServer()
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (active) getString(R.string.widget_status_streaming) else getString(R.string.widget_status_idle)
            }
            updateTile()
        }
    }

    override fun onClick() {
        val active = isAppStreaming() && isAppServer()
        val intent = Intent(this, CommandTrampolineActivity::class.java).apply {
            action = if (active) CommandTrampolineActivity.ACTION_STOP_STREAMING
            else CommandTrampolineActivity.ACTION_START_SERVER
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivitySafely(intent)
    }
}

/** The client tile of WFAS v2: it connects to the fixed address set in the app (Settings > Shortcuts). */
class ClientTileService : BaseStreamingTileService() {

    override fun onStartListening() {
        val active = isAppStreaming() && !isAppServer()
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (active) getString(R.string.widget_status_connected) else getString(R.string.widget_status_idle)
            }
            updateTile()
        }
    }

    override fun onClick() {
        val active = isAppStreaming() && !isAppServer()

        if (active) {
            val intent = Intent(this, CommandTrampolineActivity::class.java).apply {
                action = CommandTrampolineActivity.ACTION_STOP_STREAMING
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivitySafely(intent)
        } else {
            // Leggiamo l'IP fisso dal DataStore in modo sincrono (sicuro in questo thread)
            val ip = runBlocking {
                applicationContext.settingsDataStore.data.first()[stringPreferencesKey("client_tile_ip")] ?: ""
            }

            if (ip.isNotBlank()) {
                val intent = Intent(this, CommandTrampolineActivity::class.java).apply {
                    action = CommandTrampolineActivity.ACTION_CONNECT_CLIENT
                    putExtra(CommandTrampolineActivity.EXTRA_CLIENT_IP, ip)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivitySafely(intent)
            } else {
                // This is the WFAS v2 tile: without a fixed address it only
                // opens the app. WFAS v3 has tiles of its own (LastServerTileService,
                // PairTileService), which play a paired server.
                startActivitySafely(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

// -- WFAS v3 ----------------------------------------------------------------------------------

/*
 * The tiles of WFAS v3. They read the snapshot the app leaves them (V3Access):
 * the paired servers, whether v3 is the protocol, the server used last and
 * the one playing. A tile that cannot do anything (v3 off, nothing paired, a
 * pairing paused as a precaution) is unavailable and says why.
 */
abstract class V3TileService : BaseStreamingTileService() {

    protected fun playingAsClient(): Boolean = isAppStreaming() && !isAppServer()

    protected fun show(state: Int, label: CharSequence, subtitle: CharSequence?, icon: android.graphics.drawable.Icon? = null) {
        qsTile?.apply {
            this.state = state
            this.label = label
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) this.subtitle = subtitle
            if (icon != null) this.icon = icon
            updateTile()
        }
    }
}

/** Plays the paired server used last, or stops it. */
class LastServerTileService : V3TileService() {

    override fun onStartListening() {
        val snap = V3Access.read(this)
        val last = snap.last
        val playing = snap.playing
        when {
            !snap.v3On -> show(Tile.STATE_UNAVAILABLE, getString(R.string.v3_tile_last), getString(R.string.v3_access_off))
            playing != null && playingAsClient() -> show(Tile.STATE_ACTIVE, getString(R.string.v3_tile_last), playing.shown)
            last == null -> show(Tile.STATE_UNAVAILABLE, getString(R.string.v3_tile_last), getString(
                if (snap.pairs.isEmpty()) R.string.v3_tile_none else R.string.v3_tile_choose))
            else -> show(Tile.STATE_INACTIVE, getString(R.string.v3_tile_last), last.shown)
        }
    }

    override fun onClick() {
        val snap = V3Access.read(this)
        startActivitySafely(
            if (snap.playing != null && playingAsClient()) V3Access.stopIntent(this) else V3Access.lastIntent(this)
        )
    }
}

/**
 * One paired server. Tile [index] is given a pairing when it is added (the
 * one the app asked for, or the first that no other tile shows) and keeps it
 * while it is paired; its label is the server's name and its icon the
 * server's badge, as in the app.
 */
abstract class PairTileService(private val index: Int) : V3TileService() {

    override fun onTileAdded() {
        V3Access.resolveTile(this, index)
        onStartListening()
    }

    override fun onTileRemoved() {
        V3Access.bind(this, index, null)
    }

    override fun onStartListening() {
        val snap = V3Access.read(this)
        val pair = V3Access.resolveTile(this, index, snap)
        val fallback = getString(R.string.v3_tile_pair, index + 1)
        when {
            !snap.v3On -> show(Tile.STATE_UNAVAILABLE, pair?.shown ?: fallback, getString(R.string.v3_access_off))
            pair == null -> show(Tile.STATE_UNAVAILABLE, fallback, getString(R.string.v3_tile_none))
            pair.suspect -> show(Tile.STATE_UNAVAILABLE, pair.shown, getString(R.string.v3_tile_suspect), glyph(pair))
            snap.playingPair == pair.slot && playingAsClient() ->
                show(
                    Tile.STATE_ACTIVE, pair.shown,
                    // Connected only while the audio arrives; until then it is searching.
                    getString(if (snap.receiving) R.string.widget_status_connected else R.string.notif_connecting),
                    glyph(pair),
                )
            else -> show(Tile.STATE_INACTIVE, pair.shown, getString(R.string.v3_tile_tap), glyph(pair))
        }
    }

    override fun onClick() {
        val snap = V3Access.read(this)
        val pair = V3Access.resolveTile(this, index, snap) ?: return
        startActivitySafely(
            if (snap.playingPair == pair.slot && playingAsClient()) V3Access.stopIntent(this)
            else V3Access.connectIntent(this, pair)
        )
    }

    private fun glyph(pair: V3Access.SavedPair): android.graphics.drawable.Icon =
        android.graphics.drawable.Icon.createWithBitmap(
            V3Access.pairGlyph(this, pair.name, 48f, androidx.compose.ui.graphics.Color.White, cutOut = true)
        )
}

class PairTile1Service : PairTileService(0)
class PairTile2Service : PairTileService(1)
class PairTile3Service : PairTileService(2)
class PairTile4Service : PairTileService(3)

