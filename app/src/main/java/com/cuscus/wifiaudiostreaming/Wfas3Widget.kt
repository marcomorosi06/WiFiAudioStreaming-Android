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
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.cuscus.wifiaudiostreaming.ui.theme.MonoDark
import com.cuscus.wifiaudiostreaming.ui.theme.MonoLight
import com.cuscus.wifiaudiostreaming.ui.theme.PulseDark
import com.cuscus.wifiaudiostreaming.ui.theme.PulseLight

/*
 * The "Paired servers" widget of WFAS v3, in the manner of Material 3
 * Expressive as far as a widget can go: a very round container; at the top
 * the state in words and one large round button that plays the server used
 * last (a rounded square while it plays, with stop); under it every paired
 * server with its own badge (the shape the app gives it), playing in the
 * primary container. A tap on a server plays it, a tap on the one playing
 * stops it. It reads the snapshot the app leaves (V3Access) and changes when
 * the app syncs it. The colours are the wallpaper's or the app's, as in the
 * app.
 */

/** The theme of the widgets: black and white, the wallpaper colours or the app's own palette, as the app's settings say. */
@Composable
fun WfasGlanceTheme(context: Context, content: @Composable () -> Unit) {
    val snap = V3Access.read(context)
    val dynamic = snap.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    when {
        snap.monochrome -> GlanceTheme(colors = ColorProviders(light = MonoLight, dark = MonoDark), content = content)
        dynamic -> GlanceTheme(content = content)
        else -> GlanceTheme(colors = ColorProviders(light = PulseLight, dark = PulseDark), content = content)
    }
}

class PairsWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val play = Icons.Rounded.PlayArrow.toBitmap(context, 28f)
        val stop = Icons.Rounded.Stop.toBitmap(context, 28f)
        val headphones = Icons.Rounded.Headphones.toBitmap(context, 18f)
        provideContent {
            // Read so that every sync composes the widget again; the data is the snapshot.
            currentState(V3Access.WIDGET_VERSION)
            val snap = V3Access.read(context)
            WfasGlanceTheme(context) {
                PairsWidgetContent(context, snap, play, stop, headphones)
            }
        }
    }
}

class PairsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = PairsWidget()
}

@Composable
private fun PairsWidgetContent(
    context: Context,
    snap: V3Access.Snapshot,
    play: android.graphics.Bitmap,
    stop: android.graphics.Bitmap,
    headphones: android.graphics.Bitmap,
) {
    // The session comes from the engine (V3Access.setClient), checked to be
    // of this process: not from the "streaming" flag of the home screen,
    // which is set as soon as the client starts searching and can outlive
    // the process that set it.
    // [playing]: the server the client is busy with (a tap stops it);
    // [receiving]: connected and the audio arriving, the only case told as
    // "Listening to".
    val playing = snap.playing?.takeIf { snap.v3On }
    val receiving = playing != null && snap.receiving
    val last = snap.last
    val colors = GlanceTheme.colors

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(if (receiving) colors.primaryContainer else colors.widgetBackground)
            .cornerRadius(32.dp)
            .padding(16.dp),
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity<MainActivity>()),
            ) {
                Text(
                    context.getString(R.string.v3_widget_title),
                    style = TextStyle(color = if (receiving) colors.onPrimaryContainer else colors.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    when {
                        !snap.v3On -> context.getString(R.string.v3_access_off)
                        playing != null && receiving -> context.getString(R.string.v3_widget_playing, playing.shown)
                        playing != null -> context.getString(R.string.v3_widget_connecting, playing.shown)
                        snap.pairs.isEmpty() -> context.getString(R.string.v3_tile_none)
                        last != null -> context.getString(R.string.v3_widget_last, last.shown)
                        else -> context.getString(R.string.v3_tile_choose)
                    },
                    style = TextStyle(color = if (receiving) colors.onPrimaryContainer else colors.onSurfaceVariant, fontSize = 13.sp),
                    maxLines = 2,
                )
            }
            if (snap.v3On && (playing != null || last != null)) {
                Spacer(GlanceModifier.width(12.dp))
                // The large button: a circle that plays the server used last, a
                // rounded square that stops the one playing.
                Box(
                    modifier = GlanceModifier
                        .size(56.dp)
                        .background(if (playing != null) colors.primary else colors.primaryContainer)
                        .cornerRadius(if (playing != null) 18.dp else 28.dp)
                        .clickable(actionStartActivity(if (playing != null) V3Access.stopIntent(context) else V3Access.lastIntent(context))),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(if (playing != null) stop else play),
                        contentDescription = context.getString(if (playing != null) R.string.widget_disconnect else R.string.v3_tile_last),
                        modifier = GlanceModifier.size(28.dp),
                        colorFilter = ColorFilter.tint(if (playing != null) colors.onPrimary else colors.onPrimaryContainer),
                    )
                }
            }
        }
        Spacer(GlanceModifier.height(12.dp))
        if (snap.v3On && snap.pairs.isNotEmpty()) {
            LazyColumn(modifier = GlanceModifier.fillMaxWidth()) {
                items(snap.pairs, itemId = { it.slot.toLong() }) { pair ->
                    Column {
                        PairRow(context, pair, on = playing?.slot == pair.slot, receiving = receiving, headphones = headphones)
                        Spacer(GlanceModifier.height(4.dp))
                    }
                }
            }
        }
    }
}

/**
 * One paired server: its badge, its name, what a tap does; the one the
 * client is busy with in the primary colours, told "Connecting" until the
 * audio arrives ([receiving]).
 */
@Composable
private fun PairRow(context: Context, pair: V3Access.SavedPair, on: Boolean, receiving: Boolean, headphones: android.graphics.Bitmap) {
    val colors = GlanceTheme.colors
    // In the primary colours only while the audio arrives.
    val lit = on && receiving
    val badge = V3Access.pairGlyph(context, pair.name, 40f, Color.White, cutOut = false)
    val action = when {
        on -> V3Access.stopIntent(context)
        else -> V3Access.connectIntent(context, pair)
    }
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(if (lit) colors.primary else colors.secondaryContainer)
            .cornerRadius(if (lit) 28.dp else 16.dp)
            .clickable(actionStartActivity(action))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = GlanceModifier.size(40.dp), contentAlignment = Alignment.Center) {
            Image(
                provider = ImageProvider(badge),
                contentDescription = null,
                modifier = GlanceModifier.size(40.dp),
                colorFilter = ColorFilter.tint(if (lit) colors.onPrimary else colors.primary),
            )
            Image(
                provider = ImageProvider(headphones),
                contentDescription = null,
                modifier = GlanceModifier.size(18.dp),
                colorFilter = ColorFilter.tint(if (lit) colors.primary else colors.onPrimary),
            )
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                pair.shown,
                style = TextStyle(color = if (lit) colors.onPrimary else colors.onSecondaryContainer, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(
                context.getString(
                    when {
                        on && receiving -> R.string.v3_widget_tap_stop
                        on -> R.string.notif_connecting
                        pair.suspect -> R.string.v3_tile_suspect
                        else -> R.string.v3_tile_tap
                    }
                ),
                style = TextStyle(color = if (lit) colors.onPrimary else colors.onSecondaryContainer, fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}
