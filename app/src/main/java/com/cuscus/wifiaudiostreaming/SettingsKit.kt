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
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.cuscus.wifiaudiostreaming

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.LocalIndication
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.cuscus.wifiaudiostreaming.ui.theme.SettingsPageTitle
import com.cuscus.wifiaudiostreaming.ui.theme.SettingsRowTitle
import kotlinx.coroutines.delay

/*
 * The building blocks of the settings pages, in the grouped style of Material 3
 * Expressive: rows of a group touch, very round at the group's ends and barely
 * round between; each row leads with a badge in a MaterialShapes shape that
 * morphs into a circle under the finger, with a spring squish and a haptic
 * tick. A page opens with its badge and a large title in the display face,
 * then, on most pages, a hero that shows what the page is set to
 * (SettingsArt.kt). With calm motion what loops moves at a tenth of its speed.
 */

private val OUTER_RADIUS = 28.dp
private val INNER_RADIUS = 6.dp

/** The shape of row [index] of a group of [count]: round at the group's ends. */
fun settingsGroupShape(index: Int, count: Int): Shape = when {
    count <= 1 -> RoundedCornerShape(OUTER_RADIUS)
    index == 0 -> RoundedCornerShape(topStart = OUTER_RADIUS, topEnd = OUTER_RADIUS, bottomEnd = INNER_RADIUS, bottomStart = INNER_RADIUS)
    index == count - 1 -> RoundedCornerShape(topStart = INNER_RADIUS, topEnd = INNER_RADIUS, bottomEnd = OUTER_RADIUS, bottomStart = OUTER_RADIUS)
    else -> RoundedCornerShape(INNER_RADIUS)
}

/**
 * [content] on a shape that goes from [from] to [to] as [morphed] turns on,
 * on the default spatial spring (it overshoots a little and settles), turned
 * by [rotation] degrees.
 */
@Composable
fun MorphBadge(
    from: RoundedPolygon,
    to: RoundedPolygon,
    morphed: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    rotation: Float = 0f,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val morph = remember(from, to) { Morph(from, to) }
    val progress by animateFloatAsState(if (morphed) 1f else 0f, Motion.defaultSpatial(), label = "badgeMorph")
    val shown by animateColorAsState(color, Motion.defaultEffects(), label = "badgeColor")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(shown, MorphShape(morph, progress, rotation)),
        content = content,
    )
}

/** A step from 0 to [steps] - 1 that moves on every [periodMs] (ten times slower with calm motion). */
@Composable
fun rememberBeat(periodMs: Long, steps: Int): Int {
    var beat by remember { mutableIntStateOf(0) }
    val period by rememberUpdatedState((periodMs / Motion.ambient()).toLong())
    LaunchedEffect(steps) {
        while (true) {
            delay(period)
            beat = (beat + 1) % steps
        }
    }
    return beat
}

/**
 * The top of a page: its badge ([icon] in [shape] and [tone]), its [title]
 * large in the display face and, under it, what the page holds.
 */
@Composable
fun SettingsPageHeader(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    shape: RoundedPolygon,
    tone: Tone,
    modifier: Modifier = Modifier,
    onTitleClick: (() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
        MorphBadge(from = shape, to = shape, morphed = false, color = tone.container, modifier = Modifier.size(56.dp)) {
            Icon(icon, contentDescription = null, tint = tone.onContainer, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = SettingsPageTitle,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .semantics { heading() }
                .then(
                    if (onTitleClick != null) {
                        Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTitleClick)
                    } else {
                        Modifier
                    }
                ),
        )
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * One row of a list of pages or results: a badge ([icon] in [shape] and
 * [tone]) that morphs into a circle under the finger, a [title], a [summary]
 * that wraps as long as it needs, and a chevron that nudges forward. A
 * [selected] row (the page open beside the list, on a wide screen) takes the
 * secondary container.
 */
@Composable
fun SettingsNavRow(
    shape: Shape,
    icon: ImageVector,
    badge: RoundedPolygon,
    tone: Tone,
    title: String,
    summary: String?,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScale(interaction, 0.97f)
    val nudge by animateFloatAsState(if (pressed) 6f else 0f, Motion.fastSpatial(), label = "navNudge")
    val back by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        Motion.defaultEffects(),
        label = "navBack",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(back)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        MorphBadge(from = badge, to = MaterialShapes.Circle, morphed = pressed || selected, color = tone.container, modifier = Modifier.size(44.dp)) {
            Icon(icon, contentDescription = null, tint = tone.onContainer, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = SettingsRowTitle, color = MaterialTheme.colorScheme.onSurface)
            if (summary != null) {
                Spacer(Modifier.height(2.dp))
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.graphicsLayer { translationX = nudge },
        )
    }
}
