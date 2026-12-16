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

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.graphics.shapes.toPath
import com.cuscus.wifiaudiostreaming.wfas3.Wfas3PairInfo
import org.json.JSONArray
import org.json.JSONObject

/*
 * WFAS v3 outside the app: the quick settings tiles (the server used last,
 * and one per paired server), the "Paired servers" widget and the launcher
 * shortcuts, one per paired server.
 *
 * They run when the app's screen is not there, often in a process where the
 * v3 engine has not started, so they cannot ask it for the pairings. The app
 * leaves them a snapshot here instead, every time the pairings, the protocol
 * or the session change (sync): for each paired server its slot and its name,
 * and nothing else - no key, no address. Guests are left out: they are
 * forgotten when they leave. The snapshot is in its own preferences file,
 * excluded from backup and device transfer (res/xml), so a slot of this
 * phone never points at another phone's pairing.
 *
 * A server is named by its slot and its name together: a slot freed by a
 * removed pairing and taken by a new one does not inherit the old one's
 * tiles or shortcuts. Every request goes through CommandTrampolineActivity
 * (not exported) and is checked again in the app against the engine's own
 * list before anything connects (MainActivity, ConnectPair).
 */
object V3Access {

    private const val PREFS = "wfas3_access"
    private const val KEY_PAIRS = "pairs"
    private const val KEY_V3_ON = "v3_on"
    private const val KEY_LAST = "last_pair"
    private const val KEY_PLAYING = "playing_pair"
    private const val KEY_RECEIVING = "receiving"
    private const val KEY_CLIENT_RUN = "client_run"
    private const val KEY_DYNAMIC = "dynamic_color"
    private const val KEY_MONO = "monochrome"
    private const val KEY_TILE = "tile_"

    /** How many tiles there are for single paired servers (PairTile1Service..PairTile4Service). */
    const val PAIR_TILES = 4

    /** How many paired servers get a launcher shortcut, besides the two static ones. */
    private const val MAX_SHORTCUTS = 3
    private const val SHORTCUT_PREFIX = "pair_"

    /** The lavender of the launcher icon's headphones, for the shortcut icons. */
    private val ICON_INK = Color(0xFFB49DE8)

    /** A paired server as the tiles, the widget and the shortcuts know it. */
    data class SavedPair(val slot: Int, val name: String, val suspect: Boolean) {
        val shown: String get() = name.trim().ifEmpty { "?" }
        fun sameAs(slot: Int, name: String): Boolean = this.slot == slot && this.name.trim() == name.trim()
    }

    /**
     * Names this process. The client session is saved with it, so a session
     * left behind by a process that is gone (killed, crashed, updated) is not
     * taken for a live one: its pair is not shown as playing.
     */
    private val CLIENT_RUN: String = java.util.UUID.randomUUID().toString()

    /**
     * What the app left for them: the pairings, whether v3 is the protocol,
     * the server used last and the one of the client session. [playingPair]
     * is the server the client is busy with (searching, connecting, waiting
     * or connected: a tap on it stops it); [receiving] is true only while the
     * session is connected and the audio is arriving.
     */
    data class Snapshot(
        val pairs: List<SavedPair>,
        val v3On: Boolean,
        val lastPair: Int,
        val playingPair: Int,
        val receiving: Boolean,
        val dynamicColor: Boolean,
        val monochrome: Boolean,
    ) {
        val last: SavedPair? get() = pairs.firstOrNull { it.slot == lastPair } ?: pairs.singleOrNull()
        val playing: SavedPair? get() = pairs.firstOrNull { it.slot == playingPair }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun read(context: Context): Snapshot {
        val p = prefs(context)
        val pairs = runCatching {
            val array = JSONArray(p.getString(KEY_PAIRS, "[]"))
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                SavedPair(o.getInt("slot"), o.getString("name"), o.optBoolean("suspect", false))
            }
        }.getOrDefault(emptyList())
        val v3On = p.getBoolean(KEY_V3_ON, false)
        // Only a session of this process is live.
        val live = v3On && p.getString(KEY_CLIENT_RUN, null) == CLIENT_RUN
        val playingPair = if (live) p.getInt(KEY_PLAYING, -1) else -1
        return Snapshot(
            pairs = pairs,
            v3On = v3On,
            lastPair = p.getInt(KEY_LAST, -1),
            playingPair = playingPair,
            receiving = playingPair >= 0 && p.getBoolean(KEY_RECEIVING, false),
            dynamicColor = p.getBoolean(KEY_DYNAMIC, true),
            monochrome = p.getBoolean(KEY_MONO, false),
        )
    }

    /**
     * Called by the app when the pairings (read from the engine), the
     * protocol, the server used last or the colours change.
     * [pairs] null leaves the saved pairings as they are: the engine has not
     * been read yet, and an empty list would wipe them. The client session is
     * not saved here but by [setClient], from the engine's own state, so it
     * follows the session also while the app is closed.
     */
    suspend fun sync(
        context: Context,
        pairs: List<Wfas3PairInfo>?,
        v3On: Boolean,
        lastPair: Int,
        dynamicColor: Boolean,
        monochrome: Boolean,
    ) {
        val app = context.applicationContext
        val before = read(app)
        val saved = pairs?.filterNot { it.guest }?.map { SavedPair(it.slot, it.name, it.suspect) } ?: before.pairs
        val array = JSONArray()
        saved.forEach { array.put(JSONObject().put("slot", it.slot).put("name", it.name).put("suspect", it.suspect)) }
        val edit = prefs(app).edit()
            .putString(KEY_PAIRS, array.toString())
            .putBoolean(KEY_V3_ON, v3On)
            .putInt(KEY_LAST, lastPair)
            .putBoolean(KEY_DYNAMIC, dynamicColor)
            .putBoolean(KEY_MONO, monochrome)
        if (!v3On) edit.putInt(KEY_PLAYING, -1).putBoolean(KEY_RECEIVING, false)
        edit.apply()
        val now = read(app)
        if (now.pairs != before.pairs || now.v3On != before.v3On) updateShortcuts(app, now)
        refresh(app)
    }

    /**
     * Called by the engine (Wfas3Android) on every change of the client
     * session: [pair] is the server it is busy with, -1 when idle or
     * stopped; [receiving] is true only while connected. Saved with the
     * name of this process, and the tiles and the widget are refreshed only
     * when something they show changed.
     */
    suspend fun setClient(context: Context, pair: Int, receiving: Boolean) {
        val app = context.applicationContext
        val before = read(app)
        val rx = pair >= 0 && receiving
        if (before.playingPair == pair && before.receiving == rx &&
            prefs(app).getString(KEY_CLIENT_RUN, null) == CLIENT_RUN) return
        prefs(app).edit()
            .putInt(KEY_PLAYING, pair)
            .putBoolean(KEY_RECEIVING, rx)
            .putString(KEY_CLIENT_RUN, CLIENT_RUN)
            .apply()
        refresh(app)
    }

    /** Has the tiles and the widget read the snapshot and the session state again. */
    suspend fun refresh(context: Context) {
        refreshTiles(context.applicationContext)
        refreshWidgets(context.applicationContext)
    }

    // -- tiles ------------------------------------------------------------------------------

    /** The tile services of single paired servers, by their index. */
    val pairTileClasses: List<Class<out TileService>> = listOf(
        PairTile1Service::class.java,
        PairTile2Service::class.java,
        PairTile3Service::class.java,
        PairTile4Service::class.java,
    )

    /** The pairing tile [index] stands for, if it was given one (it may no longer exist). */
    fun boundTo(context: Context, index: Int): Pair<Int, String>? {
        val raw = prefs(context).getString(KEY_TILE + index, null) ?: return null
        return runCatching { JSONObject(raw).let { it.getInt("slot") to it.getString("name") } }.getOrNull()
    }

    fun bind(context: Context, index: Int, pair: SavedPair?) {
        val e = prefs(context).edit()
        if (pair == null) e.remove(KEY_TILE + index)
        else e.putString(KEY_TILE + index, JSONObject().put("slot", pair.slot).put("name", pair.name).toString())
        e.apply()
    }

    /**
     * The paired server tile [index] shows: the one it was given while it is
     * still paired; otherwise the first paired server no other tile shows,
     * which it is then given; null when there is none.
     */
    fun resolveTile(context: Context, index: Int, snapshot: Snapshot = read(context)): SavedPair? {
        boundTo(context, index)?.let { (slot, name) ->
            snapshot.pairs.firstOrNull { it.sameAs(slot, name) }?.let { return it }
        }
        val taken = (0 until PAIR_TILES).filter { it != index }.mapNotNull { i ->
            boundTo(context, i)?.let { (slot, name) -> snapshot.pairs.firstOrNull { it.sameAs(slot, name) } }
        }
        val free = snapshot.pairs.firstOrNull { it !in taken }
        bind(context, index, free)
        return free
    }

    private fun refreshTiles(context: Context) {
        val all = pairTileClasses + listOf(LastServerTileService::class.java, ClientTileService::class.java, ServerTileService::class.java)
        all.forEach { cls ->
            // Fails only when the tile was never added: nothing to refresh then.
            runCatching { TileService.requestListeningState(context, ComponentName(context, cls)) }
        }
    }

    /**
     * Asks the system to add the tile of [pair] to the quick settings
     * (Android 13 and later): the tile already showing it, or the first one
     * free. [onResult] gets false when all four show other servers.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun requestTile(context: Context, pair: SavedPair, onResult: (Boolean) -> Unit) {
        val snapshot = read(context)
        val index = (0 until PAIR_TILES).firstOrNull { i -> boundTo(context, i)?.let { (s, n) -> pair.sameAs(s, n) } == true }
            ?: (0 until PAIR_TILES).firstOrNull { i ->
                val bound = boundTo(context, i)
                bound == null || snapshot.pairs.none { it.sameAs(bound.first, bound.second) }
            }
        if (index == null) {
            onResult(false)
            return
        }
        bind(context, index, pair)
        val manager = context.getSystemService(StatusBarManager::class.java)
        if (manager == null) {
            onResult(false)
            return
        }
        manager.requestAddTileService(
            ComponentName(context, pairTileClasses[index]),
            pair.shown,
            Icon.createWithBitmap(pairGlyph(context, pair.name, 48f, Color.White, cutOut = true)),
            ContextCompat.getMainExecutor(context),
        ) { _ -> onResult(true) }
    }

    /** Asks the system to add the Last server tile (Android 13 and later). */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun requestLastTile(context: Context) {
        val manager = context.getSystemService(StatusBarManager::class.java) ?: return
        manager.requestAddTileService(
            ComponentName(context, LastServerTileService::class.java),
            context.getString(R.string.v3_tile_last),
            Icon.createWithResource(context, R.drawable.ic_preview_client),
            ContextCompat.getMainExecutor(context),
        ) { }
    }

    // -- intents ---------------------------------------------------------------------------

    /** The request to play [pair], through the trampoline. */
    fun connectIntent(context: Context, pair: SavedPair): Intent =
        Intent(context, CommandTrampolineActivity::class.java).apply {
            action = CommandTrampolineActivity.ACTION_CONNECT_PAIR
            putExtra(CommandTrampolineActivity.EXTRA_PAIR_SLOT, pair.slot)
            putExtra(CommandTrampolineActivity.EXTRA_PAIR_NAME, pair.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }

    fun stopIntent(context: Context): Intent =
        Intent(context, CommandTrampolineActivity::class.java).apply {
            action = CommandTrampolineActivity.ACTION_STOP_STREAMING
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun lastIntent(context: Context): Intent =
        Intent(context, CommandTrampolineActivity::class.java).apply {
            action = CommandTrampolineActivity.ACTION_CONNECT_LAST
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }

    // -- shortcuts -------------------------------------------------------------------------

    private fun shortcutId(pair: SavedPair) = SHORTCUT_PREFIX + pair.slot + "_" + Integer.toHexString(pair.name.trim().hashCode())

    private fun shortcutFor(context: Context, pair: SavedPair): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, shortcutId(pair))
            .setShortLabel(pair.shown)
            .setLongLabel(context.getString(R.string.v3_shortcut_long, pair.shown))
            .setIcon(IconCompat.createWithBitmap(shortcutIcon(context, pair.name)))
            .setIntent(connectIntent(context, pair))
            .build()

    /**
     * The launcher shortcuts: the paired servers (the one used last first) as
     * dynamic shortcuts while v3 is the protocol; the pinned ones of servers no
     * longer paired, or all of them while v3 is off, disabled with the reason.
     */
    private fun updateShortcuts(context: Context, snapshot: Snapshot) {
        runCatching {
            val usable = snapshot.pairs.filterNot { it.suspect }
            val ordered = (listOfNotNull(snapshot.last) + usable).distinct().filterNot { it.suspect }
            val room = (ShortcutManagerCompat.getMaxShortcutCountPerActivity(context) - 2).coerceIn(0, MAX_SHORTCUTS)
            val wanted = if (snapshot.v3On) ordered.take(room).map { shortcutFor(context, it) } else emptyList()
            ShortcutManagerCompat.setDynamicShortcuts(context, wanted)

            val live = if (snapshot.v3On) usable.map { shortcutId(it) }.toSet() else emptySet()
            val pinned = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
                .map { it.id }.filter { it.startsWith(SHORTCUT_PREFIX) }
            val gone = pinned.filterNot { it in live }
            if (gone.isNotEmpty()) {
                val why = context.getString(if (snapshot.v3On) R.string.v3_shortcut_gone else R.string.v3_access_off)
                ShortcutManagerCompat.disableShortcuts(context, gone, why)
            }
            val back = pinned.filter { it in live }
            if (back.isNotEmpty()) ShortcutManagerCompat.enableShortcuts(context, usable.filter { shortcutId(it) in back }.map { shortcutFor(context, it) })
        }
    }

    /** Whether the launcher can pin a shortcut for a paired server. */
    fun canPin(context: Context): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** Asks the launcher to pin a shortcut that plays [pair]. */
    fun requestPin(context: Context, pair: SavedPair): Boolean =
        runCatching { ShortcutManagerCompat.requestPinShortcut(context, shortcutFor(context, pair), null) }.getOrDefault(false)

    // -- widgets ---------------------------------------------------------------------------

    /** Changes on every sync, so the widgets compose again and read the snapshot anew. */
    val WIDGET_VERSION = longPreferencesKey("v3_access_version")

    private suspend fun refreshWidgets(context: Context) {
        runCatching {
            val manager = GlanceAppWidgetManager(context)
            manager.getGlanceIds(PairsWidget::class.java).forEach { id ->
                updateAppWidgetState(context, id) { it[WIDGET_VERSION] = System.nanoTime() }
                PairsWidget().update(context, id)
            }
        }
    }

    // -- glyphs ----------------------------------------------------------------------------

    /**
     * The badge of a paired server, as in the app (signatureShape of its
     * name), [sizeDp] wide in [color], with headphones: cut out of it when
     * [cutOut] (a one-colour tile icon), otherwise left to be drawn on top.
     */
    fun pairGlyph(context: Context, name: String, sizeDp: Float, color: Color, cutOut: Boolean): Bitmap {
        val density = context.resources.displayMetrics.density
        val px = (sizeDp * density).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val path = signatureShape(name).toPath()
        val bounds = RectF()
        path.computeBounds(bounds, true)
        val scale = px / maxOf(bounds.width(), bounds.height()).coerceAtLeast(0.0001f)
        canvas.save()
        canvas.translate(px / 2f, px / 2f)
        canvas.scale(scale, scale)
        canvas.translate(-bounds.centerX(), -bounds.centerY())
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() })
        canvas.restore()
        if (cutOut) {
            val glyph = Icons.Rounded.Headphones.toBitmap(context, sizeDp * 0.5f)
            val at = (px - glyph.width) / 2f
            canvas.drawBitmap(glyph, at, at, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        }
        return bitmap
    }

    /** A launcher shortcut's icon: the server's badge in the icon's dark violet, headphones in its lavender. */
    private fun shortcutIcon(context: Context, name: String): Bitmap {
        val back = Color(ContextCompat.getColor(context, R.color.ic_launcher_background))
        val bitmap = pairGlyph(context, name, 48f, back, cutOut = false)
        val glyph = Icons.Rounded.Headphones.toBitmap(context, 24f, ICON_INK)
        val canvas = Canvas(bitmap)
        val at = (bitmap.width - glyph.width) / 2f
        canvas.drawBitmap(glyph, at, at, null)
        return bitmap
    }
}
