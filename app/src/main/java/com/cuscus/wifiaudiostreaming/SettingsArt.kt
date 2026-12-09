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
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.cuscus.wifiaudiostreaming

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.cuscus.wifiaudiostreaming.data.AppSettings
import com.cuscus.wifiaudiostreaming.ui.theme.SettingsGroupTitle
import com.cuscus.wifiaudiostreaming.ui.theme.SettingsPageTitle
import kotlin.math.PI
import kotlin.math.sin

/*
 * The hero at the top of a settings page: a live picture of what the page is
 * set to, not a decoration. It follows the guidance of Material 3 Expressive
 * (design.google, "Better, easier, emotional UX"; the Wear OS M3 Expressive
 * guides): expression serves function, so every element stands for a setting
 * and carries its label; shape communicates state, so a setting that is on
 * takes a shape of the library and its colour, one that is off rests as a
 * plain circle in the surface's grey, and the change between them is a morph
 * on the spatial spring; containment groups what belongs together in one
 * very round container; size and the display face give the hierarchy (the
 * number that matters most is the largest thing). In front, the only things
 * that move by themselves are the signal while audio flows and the parts
 * that stand for motion or vibration; with calm motion everything that loops
 * moves at a tenth of the speed. A screen reader skips
 * the hero: the rows under it say the same. Behind it, faint, the big shapes
 * of the library turn slowly and change shape in turn (HeroBackdrop).
 */

/** The hero of [page], following [settings]; nothing for the pages without one. */
@Composable
fun SettingsPageArt(page: SettingsPage, settings: AppSettings, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tone = settingsPageTone(page)
    // A container that leans towards the page's colour, light enough that the
    // badges on it keep their contrast.
    val top = scheme.surfaceContainerHigh
    val bottom = lerp(scheme.surfaceContainerHigh, tone.container, 0.45f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(Brush.linearGradient(listOf(top, bottom)))
            .clearAndSetSemantics {},
    ) {
        HeroBackdrop(listOf(scheme.primary, scheme.tertiary, scheme.secondary), Modifier.matchParentSize())
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth().padding(20.dp),
        ) {
            when (page) {
                SettingsPage.AUDIO -> AudioHero(settings)
                SettingsPage.CONNECTION -> ConnectionHero(settings)
                SettingsPage.PROTOCOLS -> ProtocolsHero(settings)
                SettingsPage.APPEARANCE -> AppearanceHero(settings)
                SettingsPage.SHORTCUTS -> ShortcutsHero(settings)
                SettingsPage.LEGACY -> LegacyHero(settings)
                SettingsPage.ABOUT -> AboutHero()
            }
        }
    }
}

private const val BACKDROP_TURN_MS = 36_000
private const val BACKDROP_BEAT_MS = 2_400L

/**
 * Behind the hero, three big shapes of the library, half out of its edges,
 * each turning slowly its own way and, one after the other, changing into
 * another shape on the spatial spring. Faint, so what stands in front reads
 * first; a tenth as fast with calm motion.
 */
@Composable
private fun HeroBackdrop(accents: List<Color>, modifier: Modifier) {
    val turn by rememberInfiniteTransition(label = "backdrop").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween((BACKDROP_TURN_MS / Motion.ambient()).toInt(), easing = LinearEasing)),
        label = "backdropTurn",
    )
    val beat = rememberBeat(BACKDROP_BEAT_MS, steps = 3)
    Box(modifier = modifier) {
        MorphBadge(
            from = MaterialShapes.Cookie12Sided,
            to = MaterialShapes.Flower,
            morphed = beat == 0,
            color = accents[0].copy(alpha = 0.16f),
            rotation = turn,
            modifier = Modifier.align(Alignment.TopStart).offset { IntOffset(-70.dp.roundToPx(), -60.dp.roundToPx()) }.size(190.dp),
        )
        MorphBadge(
            from = MaterialShapes.SoftBurst,
            to = MaterialShapes.Cookie9Sided,
            morphed = beat == 1,
            color = accents[1].copy(alpha = 0.18f),
            rotation = -turn * 1.4f,
            modifier = Modifier.align(Alignment.BottomEnd).offset { IntOffset(46.dp.roundToPx(), 50.dp.roundToPx()) }.size(150.dp),
        )
        MorphBadge(
            from = MaterialShapes.Clover4Leaf,
            to = MaterialShapes.Sunny,
            morphed = beat == 2,
            color = accents[2].copy(alpha = 0.14f),
            rotation = turn * 2f,
            modifier = Modifier.align(Alignment.TopEnd).offset { IntOffset(-28.dp.roundToPx(), 18.dp.roundToPx()) }.size(84.dp),
        )
    }
}

// -- parts ---------------------------------------------------------------------------------

/**
 * One setting: a badge that is [onShape] in [tone] while [on] and a plain
 * circle in grey while off, morphing between the two, with its [label] under
 * it. It swells a little as it turns on.
 */
@Composable
private fun StateTile(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onShape: RoundedPolygon,
    tone: Tone,
    modifier: Modifier = Modifier,
    offIcon: ImageVector = icon,
    iconTurn: Float = 0f,
) {
    val scheme = MaterialTheme.colorScheme
    val swell by animateFloatAsState(if (on) 1f else 0.9f, Motion.fastSpatial(), label = "tileSwell")
    val ink by animateColorAsState(if (on) tone.onContainer else scheme.outline, Motion.defaultEffects(), label = "tileInk")
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.widthIn(max = 96.dp)) {
        MorphBadge(
            from = MaterialShapes.Circle,
            to = onShape,
            morphed = on,
            color = if (on) tone.container else scheme.surfaceContainerHighest,
            modifier = Modifier
                .size(56.dp)
                .graphicsLayer {
                    scaleX = swell
                    scaleY = swell
                },
        ) {
            Icon(
                if (on) icon else offIcon,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(26.dp).graphicsLayer { rotationZ = iconTurn },
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (on) scheme.onSurface else scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A value in the display face, smaller than BigValue, with what it is under
 * it. In a row of them each takes an equal share ([modifier] with a weight),
 * and the caption wraps instead of being cut.
 */
@Composable
private fun SmallValue(value: String, caption: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            value,
            style = SettingsPageTitle.copy(fontSize = 26.sp, lineHeight = 30.sp),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
        )
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

/**
 * The signal: a rounded line that waves while [flowing] and lies flat when
 * not, the height of the wave on the spatial spring, the wave travelling
 * forward (a tenth as fast with calm motion). [straight] draws a cable: no
 * wave at all.
 */
@Composable
private fun SignalLine(flowing: Boolean, color: Color, modifier: Modifier = Modifier, straight: Boolean = false) {
    val height by animateFloatAsState(if (flowing && !straight) 1f else 0f, Motion.slowSpatial(), label = "waveHeight")
    val period = (1_400 / Motion.ambient()).toInt()
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing)),
        label = "wavePhase",
    )
    val faded by animateColorAsState(if (flowing) color else color.copy(alpha = 0.35f), Motion.defaultEffects(), label = "waveColor")
    Canvas(modifier = modifier.height(24.dp)) {
        val stroke = 4.dp.toPx()
        val mid = size.height / 2f
        val amp = (size.height / 2f - stroke) * height
        val wavelength = 28.dp.toPx()
        val path = Path()
        var x = stroke / 2f
        path.moveTo(x, mid + amp * sin(x / wavelength * 2f * PI.toFloat() - phase))
        while (x < size.width - stroke / 2f) {
            x += 2f
            path.lineTo(x, mid + amp * sin(x / wavelength * 2f * PI.toFloat() - phase))
        }
        drawPath(path, faded, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}

/** A big value in the display face, with its unit and a line under it. */
@Composable
private fun BigValue(value: String, unit: String?, caption: String?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = SettingsPageTitle, color = scheme.primary, maxLines = 1)
            if (unit != null) {
                Spacer(Modifier.width(4.dp))
                Text(unit, style = SettingsGroupTitle, color = scheme.primary, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
        if (caption != null) Text(caption, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
    }
}

@Composable
private fun primaryTone(): Tone = settingsPageTone(SettingsPage.AUDIO)

@Composable
private fun tertiaryTone(): Tone = settingsPageTone(SettingsPage.PROTOCOLS)

@Composable
private fun secondaryTone(): Tone = settingsPageTone(SettingsPage.CONNECTION)

// -- Audio ---------------------------------------------------------------------------------

/** The two sources, the signal that flows while one is on, and the format it leaves in. */
@Composable
private fun AudioHero(settings: AppSettings) {
    val stereo = !settings.channelConfig.equals("MONO", ignoreCase = true)
    val rate = "%.1f".format(java.util.Locale.ROOT, settings.sampleRate / 1000f).removeSuffix(".0")
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
        BigValue(rate, "kHz", stringResource(if (stereo) R.string.settings_option_stereo else R.string.settings_option_mono))
        Spacer(Modifier.weight(1f))
        // One headphone for mono, two for stereo.
        Icon(Icons.Rounded.Headphones, contentDescription = null, tint = scheme.primary, modifier = Modifier.padding(bottom = 8.dp).size(28.dp))
        AnimatedVisibility(visible = stereo, enter = fadeIn(Motion.defaultEffects()), exit = fadeOut(Motion.fastEffects())) {
            Icon(Icons.Rounded.Headphones, contentDescription = null, tint = scheme.primary, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp).size(28.dp))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        StateTile(Icons.Rounded.PhoneAndroid, stringResource(R.string.settings_summary_sources_internal), settings.streamInternal, MaterialShapes.Cookie9Sided, primaryTone())
        Spacer(Modifier.width(8.dp))
        StateTile(Icons.Rounded.Mic, stringResource(R.string.settings_summary_sources_mic), settings.streamMic, MaterialShapes.Pill, tertiaryTone())
        // The signal leaves the sources while one of them is on.
        SignalLine(settings.streamInternal || settings.streamMic, scheme.primary, Modifier.weight(1f).padding(start = 12.dp))
    }
}

// -- Connection ----------------------------------------------------------------------------

/** This phone and the other side, the link between them (Wi-Fi or USB), how it is protected and whether it comes back by itself. */
@Composable
private fun ConnectionHero(settings: AppSettings) {
    val v3 = Wfas3Settings.isV3(settings)
    val usb = settings.usbModeEnabled
    val pairs by Wfas3Android.pairs.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        StateTile(Icons.Rounded.PhoneAndroid, stringResource(R.string.art_this_phone), true, MaterialShapes.Cookie9Sided, primaryTone())
        SignalLine(flowing = true, color = MaterialTheme.colorScheme.secondary, straight = usb, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        StateTile(
            if (v3) Icons.Rounded.Devices else Icons.Rounded.Computer,
            if (v3) stringResource(R.string.art_paired_count, pairs.size) else stringResource(R.string.art_v2_server),
            on = !v3 || pairs.isNotEmpty(),
            onShape = MaterialShapes.Square,
            tone = secondaryTone(),
        )
    }
    Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
        StateTile(
            Icons.Rounded.Lock, stringResource(if (v3) R.string.art_encrypted else R.string.art_not_encrypted),
            on = v3, onShape = MaterialShapes.Cookie4Sided, tone = tertiaryTone(), offIcon = Icons.Rounded.LockOpen,
        )
        StateTile(
            if (usb) Icons.Rounded.Usb else Icons.Rounded.Wifi, if (usb) "USB" else "Wi-Fi",
            on = true, onShape = if (usb) MaterialShapes.Pill else MaterialShapes.Clover4Leaf, tone = secondaryTone(),
        )
        StateTile(
            Icons.Rounded.Autorenew, stringResource(R.string.art_autoconnect),
            on = settings.autoConnectEnabled, onShape = MaterialShapes.SoftBurst, tone = primaryTone(),
        )
    }
}

// -- Protocols -----------------------------------------------------------------------------

/**
 * How many ways to listen are on, large, and the five, each a badge that
 * takes its own shape of the library while on and rests as a grey circle
 * while off, wrapping onto a second line on a narrow screen.
 */
@Composable
private fun ProtocolsHero(settings: AppSettings) {
    val all = listOf(
        Triple("WFAS", settings.wfasMode != WfasPolicy.MODE_OFF, Icons.Rounded.Hub to MaterialShapes.Cookie9Sided),
        Triple("HTTP", settings.httpEnabled, Icons.Rounded.Language to MaterialShapes.Cookie7Sided),
        Triple("RTP", settings.rtpEnabled, Icons.Rounded.Radio to MaterialShapes.Clover4Leaf),
        Triple("DLNA", settings.dlnaEnabled, Icons.Rounded.Tv to MaterialShapes.Pill),
        Triple("Snapcast", settings.snapcastEnabled, Icons.Rounded.SpeakerGroup to MaterialShapes.Sunny),
    )
    val count = all.count { it.second }
    BigValue("$count", "/ ${all.size}", stringResource(R.string.art_protocols_on))
    FlowRow(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        all.forEachIndexed { i, (name, on, look) ->
            StateTile(look.first, name, on, look.second, if (i == 0) primaryTone() else tertiaryTone(), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

// -- Appearance ----------------------------------------------------------------------------

/**
 * A small screen of the app as it looks with these settings: the colours in
 * use as three swatches (they change at once with the wallpaper colours),
 * black with outlines when the outlined blackout is on, a mark that bounces
 * on the spatial spring or glides with calm motion, the spectrum at its foot
 * while it is on (bars or a wave, as chosen). Under it the sounds and the
 * vibration, each on or off; the vibration shakes while it is on.
 */
@Composable
private fun AppearanceHero(settings: AppSettings) {
    val scheme = MaterialTheme.colorScheme
    val wallpaper = settings.dynamicColor && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    val calm = settings.calmMotion || LocalSystemCalmMotion.current
    val outlined = settings.blackoutOutlinedUi
    val screenBack by animateColorAsState(if (outlined) Color.Black else scheme.surface, Motion.defaultEffects(), label = "previewBack")
    val beat = rememberBeat(1_200L, steps = 2)
    val hop by animateDpAsState(if (beat == 1) (-10).dp else 0.dp, if (calm) Motion.slowEffects() else Motion.fastSpatial(), label = "previewHop")

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(screenBack)
            .then(if (outlined) Modifier.border(1.dp, scheme.outline, RoundedCornerShape(24.dp)) else Modifier)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(scheme.primary, scheme.secondary, scheme.tertiary).forEachIndexed { i, swatch ->
                val shape = listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny)[i]
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .then(
                            if (outlined) Modifier.border(2.dp, swatch, PolygonShape(shape)) else Modifier.background(swatch, PolygonShape(shape))
                        )
                )
            }
            Spacer(Modifier.weight(1f))
            MorphBadge(
                from = MaterialShapes.Circle,
                to = MaterialShapes.SoftBurst,
                morphed = !calm,
                color = if (outlined) Color.Transparent else scheme.primaryContainer,
                modifier = Modifier
                    .graphicsLayer { translationY = hop.toPx() }
                    .size(40.dp)
                    .then(if (outlined) Modifier.border(2.dp, scheme.primary, RoundedCornerShape(50)) else Modifier),
            ) {
                Icon(Icons.Rounded.Animation, contentDescription = null, tint = if (outlined) scheme.primary else scheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
            }
        }
        // What the screen shows, said under it in plain words.
        Text(
            buildList {
                add(stringResource(if (wallpaper) R.string.settings_summary_colours_wallpaper else R.string.settings_summary_colours_app))
                if (calm) add(stringResource(R.string.settings_summary_calm))
            }.joinToString(", "),
            style = MaterialTheme.typography.bodyMedium,
            color = if (outlined) scheme.outline else scheme.onSurfaceVariant,
        )
        AnimatedVisibility(
            visible = settings.backgroundSpectrumEnabled,
            enter = expandVertically(Motion.defaultSpatial()) + fadeIn(Motion.defaultEffects()),
            exit = shrinkVertically(Motion.defaultSpatial()) + fadeOut(Motion.fastEffects()),
        ) {
            if (settings.backgroundSpectrumStyle == "WAVE") {
                FluidWavesPreview(outlined = outlined, groove = settings.backgroundSpectrumGroove)
            } else {
                SpectrumBars(groove = settings.backgroundSpectrumGroove, color = scheme.primary)
            }
        }
    }
    val shake = rememberBeat(220L, steps = 4)
    Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
        StateTile(Icons.Rounded.NotificationsActive, stringResource(R.string.art_sound_connect), settings.connectionSoundEnabled, MaterialShapes.Cookie7Sided, primaryTone(), offIcon = Icons.Rounded.NotificationsOff)
        StateTile(Icons.Rounded.NotificationsActive, stringResource(R.string.art_sound_disconnect), settings.disconnectionSoundEnabled, MaterialShapes.Cookie7Sided, secondaryTone(), offIcon = Icons.Rounded.NotificationsOff)
        StateTile(
            Icons.Rounded.Vibration, stringResource(R.string.art_vibration), settings.hapticsEnabled, MaterialShapes.SoftBurst, tertiaryTone(),
            iconTurn = if (settings.hapticsEnabled && !calm) listOf(0f, 8f, 0f, -8f)[shake] else 0f,
        )
    }
}

private const val FLUID_POINTS = 9
private const val FLUID_BEAT_MS = 420L

/**
 * The "Fluid waves" spectrum, drawn as the app draws it (AmbientSpectrumBackground,
 * drawExpressiveMultiBandWaveform) on a small scale: three layers, low, mid and
 * high, each a curve of cubic Beziers through points whose heights follow
 * bands of a made-up sound, moved on the slow spatial spring and rocked by
 * their own slow oscillation; filled in the containers fading downwards, or
 * drawn as lines in the accents with the outlined blackout. The groove makes
 * the waves taller.
 */
@Composable
private fun FluidWavesPreview(outlined: Boolean, groove: Int) {
    val scheme = MaterialTheme.colorScheme
    val period = (6_000 / Motion.ambient()).toInt()
    val phase by rememberInfiniteTransition(label = "fluid").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing)),
        label = "fluidPhase",
    )
    val tick = rememberBeat(FLUID_BEAT_MS, steps = 64)
    val bands = List(FLUID_POINTS + 6) { b ->
        // A made-up sound: each band jumps to a new level on every beat, never the same pattern twice in a row.
        val target = 0.15f + 0.85f * (((b * 37 + tick * 23 + (b * tick) % 7) % 11) / 10f)
        val level by animateFloatAsState(target, Motion.slowSpatial(), label = "fluidBand")
        level
    }
    val reach = 0.55f + 0.45f * (groove / 160f).coerceIn(0f, 1f)
    val fills = listOf(scheme.primaryContainer, scheme.tertiaryContainer, scheme.secondaryContainer)
    val lines = listOf(scheme.primary, scheme.tertiary, scheme.secondary)
    Canvas(modifier = Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(16.dp))) {
        val w = size.width
        val h = size.height
        for (layer in 0 until 3) {
            val points = List(FLUID_POINTS) { i ->
                val x = i.toFloat() / (FLUID_POINTS - 1) * w
                val band = bands[i + layer * 3]
                val rock = 0.5f + 0.5f * sin(phase * (0.8f + 0.3f * layer) + i * 0.9f + layer * 2.1f)
                val amp = band * (0.8f + 0.4f * rock) * reach
                x to h - (h * (0.08f - 0.02f * layer) + h * (0.62f - 0.12f * layer) * amp.coerceIn(0f, 1f))
            }
            val path = Path()
            if (outlined) path.moveTo(points[0].first, points[0].second) else {
                path.moveTo(0f, h)
                path.lineTo(points[0].first, points[0].second)
            }
            for (i in 0 until points.size - 1) {
                val (x0, y0) = points[i]
                val (x1, y1) = points[i + 1]
                val mx = x0 + (x1 - x0) / 2f
                path.cubicTo(mx, y0, mx, y1, x1, y1)
            }
            if (outlined) {
                drawPath(path, lines[layer].copy(alpha = 0.9f - 0.05f * layer), style = Stroke(width = (2.5f - 0.5f * layer).dp.toPx(), cap = StrokeCap.Round))
            } else {
                path.lineTo(w, h)
                path.close()
                drawPath(
                    path,
                    Brush.verticalGradient(
                        listOf(fills[layer].copy(alpha = 0.85f - 0.1f * layer), fills[layer].copy(alpha = 0.2f)),
                    ),
                )
            }
        }
    }
}

/** The spectrum as round bars; the groove makes them taller. */
@Composable
private fun SpectrumBars(groove: Int, color: Color) {
    val tick = rememberBeat(160L, steps = 16)
    val reach = 0.5f + 0.5f * (groove / 160f).coerceIn(0f, 1f)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth().height(32.dp)) {
        repeat(16) { b ->
            val target = (0.2f + 0.8f * ((b * 13 + tick * 7) % 9) / 8f) * reach
            val h by animateFloatAsState(target, Motion.fastSpatial(), label = "spectrumBar")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp * h.coerceIn(0.1f, 1f))
                    .clip(RoundedCornerShape(50))
                    .background(color.copy(alpha = 0.8f)),
            )
        }
    }
}

// -- Shortcuts -----------------------------------------------------------------------------

/**
 * The quick settings tiles as they appear in the panel: the Last server tile
 * of WFAS v3 (active, with the server's name, while v3 is on and something is
 * paired) and the client tile of WFAS v2 with its fixed address (dimmed
 * while none is set); then the automation apps, on or off.
 */
@Composable
private fun ShortcutsHero(settings: AppSettings) {
    val scheme = MaterialTheme.colorScheme
    val v3On = Wfas3Settings.isV3(settings)
    val pairs by Wfas3Android.pairs.collectAsState()
    val last = pairs.firstOrNull { it.slot == settings.v3LastPair && !it.guest } ?: pairs.filterNot { it.guest }.singleOrNull()
    QuickTileMock(
        label = stringResource(R.string.v3_tile_last),
        line = when {
            !v3On -> stringResource(R.string.v3_access_off)
            last != null -> last.name.trim().ifEmpty { "?" }
            else -> stringResource(R.string.v3_tile_none)
        },
        on = v3On && last != null,
    )
    QuickTileMock(
        label = stringResource(R.string.widget_client_name),
        line = settings.clientTileIp.ifBlank { stringResource(R.string.art_tile_unset) },
        on = settings.clientTileIp.isNotBlank(),
    )
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        StateTile(Icons.Rounded.Bolt, stringResource(R.string.art_automation), settings.automationEnabled, MaterialShapes.SoftBurst, tertiaryTone())
        Spacer(Modifier.width(16.dp))
        Text(
            stringResource(if (settings.automationEnabled) R.string.settings_summary_automation_on else R.string.settings_summary_automation_off),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/** A quick settings tile as the panel draws it: a pill while [on], a rounded square in grey while not. */
@Composable
private fun QuickTileMock(label: String, line: String, on: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val back by animateColorAsState(if (on) scheme.primaryContainer else scheme.surfaceContainerHighest, Motion.defaultEffects(), label = "qsBack")
    val ink by animateColorAsState(if (on) scheme.onPrimaryContainer else scheme.onSurfaceVariant, Motion.defaultEffects(), label = "qsInk")
    val corner by animateDpAsState(if (on) 40.dp else 20.dp, Motion.fastSpatial(), label = "qsCorner")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(corner))
            .background(back)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(painterResource(R.drawable.ic_preview_client), contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodySmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// -- Older devices -------------------------------------------------------------------------

/**
 * A v2 server as it is reached: open, without encryption (said plainly, in
 * the error colours), and under it the two ports and the packet size set
 * here, large.
 */
@Composable
private fun LegacyHero(settings: AppSettings) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        StateTile(Icons.Rounded.PhoneAndroid, stringResource(R.string.art_this_phone), true, MaterialShapes.Cookie9Sided, primaryTone())
        SignalLine(flowing = true, color = scheme.outline, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        // The server says it plainly: the link is not encrypted.
        StateTile(
            Icons.Rounded.LockOpen, stringResource(R.string.art_v2_server) + "\n" + stringResource(R.string.art_not_encrypted), true, MaterialShapes.Cookie4Sided,
            Tone(scheme.errorContainer, scheme.onErrorContainer, scheme.error),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        SmallValue("${settings.streamingPort}", stringResource(R.string.art_audio_port), Modifier.weight(1f))
        SmallValue("${settings.micPort}", stringResource(R.string.art_mic_port), Modifier.weight(1f))
        SmallValue("${settings.maxPayloadBytes} B", stringResource(R.string.art_packet), Modifier.weight(1f))
    }
}

// -- About ---------------------------------------------------------------------------------

/**
 * Who the app is: its icon (the themed launcher icon, in a cookie of the
 * library that turns into a flower now and then), its name large, who made it; then
 * three facts as values: the version, the licence and the number of ads and
 * trackers, which is none (Privacy_Policy.md).
 */
@Composable
private fun AboutHero() {
    val scheme = MaterialTheme.colorScheme
    val context = androidx.compose.ui.platform.LocalContext.current
    val version = androidx.compose.runtime.remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    val beat = rememberBeat(3_000L, steps = 2)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        MorphBadge(
            from = MaterialShapes.Cookie9Sided,
            to = MaterialShapes.Flower,
            morphed = beat == 1,
            color = scheme.primaryContainer,
            modifier = Modifier.size(88.dp),
        ) {
            // The themed (monochrome) layer of the launcher icon, as Android draws themed icons.
            // The layer is 108 dp with its art in the middle 66: drawn a bit larger than the badge,
            // its empty edges spill over the badge without showing.
            Icon(
                painterResource(R.drawable.ic_launcher_monochrome),
                contentDescription = null,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(104.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.app_name),
                style = SettingsPageTitle.copy(fontSize = 26.sp, lineHeight = 30.sp),
                color = scheme.onSurface,
            )
            Text("Marco Morosi", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
        }
    }
    // Three equal columns: on a narrow phone each caption wraps under its value.
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        SmallValue(version, stringResource(R.string.art_version), Modifier.weight(1f))
        SmallValue("EUPL", stringResource(R.string.art_licence), Modifier.weight(1f))
        SmallValue("0", stringResource(R.string.art_no_trackers), Modifier.weight(1f))
    }
}
