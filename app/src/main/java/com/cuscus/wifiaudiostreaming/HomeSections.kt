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

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.outlined.EnhancedEncryption
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import kotlinx.coroutines.delay
import kotlin.random.Random
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val badgeShapePool: List<RoundedPolygon> by lazy {
    listOf(
        MaterialShapes.Clover4Leaf,
        MaterialShapes.Clover8Leaf,
        MaterialShapes.Cookie4Sided,
        MaterialShapes.Cookie6Sided,
        MaterialShapes.Cookie7Sided,
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Cookie12Sided,
        MaterialShapes.Flower,
        MaterialShapes.Sunny,
        MaterialShapes.VerySunny,
        MaterialShapes.Pentagon
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val heroShapePool: List<RoundedPolygon> by lazy {
    badgeShapePool + listOf(
        MaterialShapes.Burst,
        MaterialShapes.SoftBurst,
        MaterialShapes.Gem,
        MaterialShapes.PixelCircle
    )
}

internal fun randomBadgeShape(exclude: RoundedPolygon? = null): RoundedPolygon {
    val candidates = badgeShapePool.filter { it !== exclude }
    return candidates[Random.nextInt(candidates.size)]
}

internal fun randomExpressiveShape(exclude: RoundedPolygon? = null): RoundedPolygon {
    val candidates = heroShapePool.filter { it !== exclude }
    return candidates[Random.nextInt(candidates.size)]
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveHeroBadge(
    size: androidx.compose.ui.unit.Dp,
    accent: Color,
    containerAlpha: Float = 0.16f,
    content: @Composable () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "HeroBadge")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(30000, easing = LinearEasing)),
        label = "HeroBadgeSpin"
    )

    val shape = remember { randomBadgeShape() }
    val morph = remember(shape) { Morph(MaterialShapes.Circle, shape) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { rotationZ = spin }
            .clip(MorphOutlineShape(morph, progress.value))
            .background(accent.copy(alpha = containerAlpha)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.graphicsLayer { rotationZ = -spin },
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveOnboardingOrb(
    size: androidx.compose.ui.unit.Dp,
    accent: Color,
    shapeSeed: Int,
    swipeOffset: Float,
    content: @Composable () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "OnboardOrb")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing)),
        label = "OnboardOrbSpin"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            tween(2600, easing = FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "OnboardOrbBreathe"
    )

    val shape = remember(shapeSeed) {
        badgeShapePool[(shapeSeed * 7 + 3) % badgeShapePool.size]
    }
    val morph = remember(shape) { Morph(MaterialShapes.Circle, shape) }
    val progress = remember(shapeSeed) { Animatable(0f) }

    LaunchedEffect(shapeSeed) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }

    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    val halo = 1.22f + (breathe - 1f) * 2f
                    scaleX = halo
                    scaleY = halo
                    alpha = 0.10f
                    rotationZ = -spin * 0.7f
                    translationX = swipeOffset * 90f
                }
                .clip(MorphOutlineShape(morph, progress.value))
                .background(accent)
        )
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    rotationZ = spin + swipeOffset * 40f
                    scaleX = breathe
                    scaleY = breathe
                    translationX = swipeOffset * 160f
                    alpha = 1f - kotlin.math.abs(swipeOffset).coerceAtMost(1f) * 0.6f
                }
                .clip(MorphOutlineShape(morph, progress.value))
                .background(accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.graphicsLayer { rotationZ = -(spin + swipeOffset * 40f) },
                contentAlignment = Alignment.Center
            ) {
                content()
            }
        }
    }
}

@Composable
fun SectionHeader(
    label: String,
    accent: Color,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Black,
            letterSpacing = 2.sp,
            color = accent,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MorphIconBadge(
    icon: ImageVector,
    active: Boolean,
    activeColor: Color,
    idleColor: Color,
    contentActive: Color,
    contentIdle: Color,
    size: androidx.compose.ui.unit.Dp = 52.dp
) {
    var toShape by remember {
        mutableStateOf(if (active) randomBadgeShape() else MaterialShapes.Circle)
    }
    var fromShape by remember { mutableStateOf(toShape) }
    var morphKey by remember { mutableStateOf(0) }

    LaunchedEffect(active) {
        val target =
            if (active) randomBadgeShape(exclude = toShape) else MaterialShapes.Circle
        if (target !== toShape) {
            fromShape = toShape
            toShape = target
            morphKey++
        }
    }

    val progress = remember(morphKey) { Animatable(if (morphKey == 0) 1f else 0f) }

    LaunchedEffect(morphKey) {
        if (morphKey != 0) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    val morph = remember(fromShape, toShape) { Morph(fromShape, toShape) }
    val container by animateColorAsState(
        targetValue = if (active) activeColor else idleColor,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "BadgeContainer"
    )
    val content by animateColorAsState(
        targetValue = if (active) contentActive else contentIdle,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "BadgeContent"
    )

    Box(
        modifier = Modifier
            .size(size)
            .clip(MorphOutlineShape(morph, progress.value))
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(size * 0.46f)
        )
    }
}

@Composable
fun ExpressiveToggleTile(
    icon: ImageVector,
    activeIcon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val corner by animateDpAsState(
        targetValue = if (pressed) 14.dp else if (checked) 30.dp else 24.dp,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "TileCorner"
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "TileScale"
    )
    val container by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f)
            checked -> accent.copy(alpha = 0.16f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "TileContainer"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(corner))
            .background(container)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled
            ) {
                haptics.toggle(!checked)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MorphIconBadge(
            icon = if (checked) activeIcon else icon,
            active = checked,
            activeColor = accent,
            idleColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentActive = MaterialTheme.colorScheme.surfaceContainerLowest,
            contentIdle = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.width(12.dp))

        Switch(
            checked = checked,
            onCheckedChange = {
                haptics.toggle(it)
                onCheckedChange(it)
            },
            enabled = enabled
        )
    }
}

data class ChoiceOption(
    val icon: ImageVector,
    val label: String,
    val value: String
)

@Composable
fun ExpressiveChoiceRow(
    options: List<ChoiceOption>,
    selectedValue: String,
    accent: Color,
    onSelect: (String) -> Unit
) {
    val haptics = rememberAppHaptics()
    var pulseIndex by remember { mutableStateOf(-1) }
    var pulseTick by remember { mutableStateOf(0) }

    LaunchedEffect(pulseTick) {
        if (pulseIndex >= 0) {
            delay(200)
            pulseIndex = -1
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        options.forEachIndexed { index, option ->
            val offset = if (pulseIndex < 0) Int.MAX_VALUE else index - pulseIndex
            val isPressed = offset == 0
            val isNeighbour = offset == -1 || offset == 1

            val pop by animateFloatAsState(
                targetValue = if (isPressed) 1.05f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "PillPop"
            )
            val squeezeX by animateFloatAsState(
                targetValue = if (isNeighbour) 0.94f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "PillSqueeze"
            )
            val squeezeY by animateFloatAsState(
                targetValue = if (isNeighbour) 1.02f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "PillSqueezeY"
            )
            val originX = when (offset) {
                -1 -> 0f
                1 -> 1f
                else -> 0.5f
            }

            ExpressiveChoicePill(
                icon = option.icon,
                label = option.label,
                selected = selectedValue == option.value,
                accent = accent,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(originX, 0.5f)
                        scaleX = pop * squeezeX
                        scaleY = pop * squeezeY
                    }
            ) {
                haptics.confirm()
                pulseIndex = index
                pulseTick++
                onSelect(option.value)
            }
        }
    }
}

@Composable
fun ExpressiveChoicePill(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val container by animateColorAsState(
        targetValue = if (selected) accent else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "PillContainer"
    )
    val content by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.surfaceContainerLowest
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "PillContent"
    )
    val corner by animateDpAsState(
        targetValue = if (selected) 22.dp else 14.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "PillCorner"
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(container)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = content,
            maxLines = 1
        )
    }
}

@Composable
fun ExpressiveSourceSection(
    streamInternal: Boolean,
    streamMic: Boolean,
    isMulticast: Boolean,
    rtpEnabled: Boolean,
    httpEnabled: Boolean,
    dlnaEnabled: Boolean = false,
    snapcastEnabled: Boolean = false,
    securityMode: String,
    authKey: String,
    encryptionEnabled: Boolean,
    accent: Color,
    onStreamInternalChange: (Boolean) -> Unit,
    onStreamMicChange: (Boolean) -> Unit,
    onMulticastChange: (Boolean) -> Unit,
    onSecurityChange: (String, String) -> Unit,
    onEncryptionChange: (Boolean) -> Unit,
    // False with WFAS v3: its pairing replaces the v2 security modes.
    showV2Security: Boolean = true,
    // False with WFAS v3: the v3 server card has its own picture of it.
    showTransmission: Boolean = true
) {
    val secMode = securityMode.uppercase()
    // RTP e HTTP trasmettono entrambi a tutti gli ascoltatori: con uno dei due
    // attivo il multicast e' imposto e il toggle va bloccato.
    val lockingProtocols = ProtocolStatus.names(
        wfas = false,
        rtp = rtpEnabled,
        http = httpEnabled,
        dlna = dlnaEnabled,
        snapcast = snapcastEnabled
    )
    val multicastLocked = lockingProtocols.isNotEmpty()
    val multicastActive = isMulticast || multicastLocked

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.source_selector_title), accent)

        ExpressiveToggleTile(
            icon = Icons.Outlined.Speaker,
            activeIcon = Icons.Filled.Speaker,
            title = stringResource(R.string.internal_audio_title),
            subtitle = stringResource(R.string.internal_audio_subtitle),
            checked = streamInternal,
            accent = accent,
            onCheckedChange = onStreamInternalChange
        )
        Spacer(Modifier.height(10.dp))
        ExpressiveToggleTile(
            icon = Icons.Outlined.Mic,
            activeIcon = Icons.Filled.Mic,
            title = stringResource(R.string.microphone_title),
            subtitle = stringResource(R.string.microphone_subtitle),
            checked = streamMic,
            accent = accent,
            onCheckedChange = onStreamMicChange
        )

        if (showTransmission) {
        Spacer(Modifier.height(28.dp))
        SectionHeader(stringResource(R.string.transmission_mode_title), accent)

        ExpressiveToggleTile(
            icon = if (multicastActive) Icons.Outlined.Groups else Icons.Outlined.Person,
            activeIcon = if (multicastActive) Icons.Filled.Groups else Icons.Filled.Person,
            title = stringResource(
                if (multicastActive) R.string.multicast_mode_title else R.string.unicast_mode_title
            ),
            subtitle = when {
                multicastLocked -> stringResource(R.string.multicast_mode_desc)
                multicastActive -> stringResource(R.string.multicast_mode_desc)
                else -> stringResource(R.string.unicast_mode_desc)
            },
            checked = multicastActive,
            enabled = !multicastLocked,
            accent = accent,
            onCheckedChange = onMulticastChange
        )

        AnimatedVisibility(
            visible = multicastLocked,
            enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(240, delayMillis = 60)),
            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
        ) {
            Column {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .padding(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = accent
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.multicast_locked_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Black,
                                color = accent
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.titleSmall,
                                color = accent.copy(alpha = 0.6f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.multicast_locked_by,
                                    ProtocolStatus.join(
                                        lockingProtocols,
                                        stringResource(R.string.list_and)
                                    )
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = accent.copy(alpha = 0.85f)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.multicast_locked_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        }

        if (showV2Security) {
        Spacer(Modifier.height(28.dp))
        SectionHeader(stringResource(R.string.settings_group_security), accent)

        ExpressiveChoiceRow(
            options = listOf(
                ChoiceOption(Icons.Outlined.LockOpen, stringResource(R.string.sec_mode_off), "OFF"),
                ChoiceOption(Icons.Outlined.PersonAdd, stringResource(R.string.sec_mode_ask), "ASK"),
                ChoiceOption(Icons.Outlined.Key, stringResource(R.string.sec_mode_key), "KEY"),
                ChoiceOption(Icons.Outlined.QrCode2, stringResource(R.string.sec_mode_qr), "QR")
            ),
            selectedValue = secMode,
            accent = accent,
            onSelect = { onSecurityChange(it, authKey) }
        )

        AnimatedVisibility(
            visible = secMode == "QR",
            enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(240, delayMillis = 60)),
            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
        ) {
            Column {
                Spacer(Modifier.height(12.dp))
                QrSecurityInfoCard(accent = accent)
            }
        }

        AnimatedVisibility(
            visible = secMode == "KEY",
            enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(240, delayMillis = 60)),
            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
        ) {
            Column {
                Spacer(Modifier.height(12.dp))
                var keyText by remember { mutableStateOf(authKey) }
                var keyVisible by remember { mutableStateOf(false) }
                val haptics = rememberAppHaptics()
                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it; onSecurityChange(securityMode, it) },
                    label = { Text(stringResource(R.string.settings_item_auth_key_title)) },
                    leadingIcon = { Icon(Icons.Outlined.VpnKey, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = {
                            keyVisible = !keyVisible
                            haptics.toggle(keyVisible)
                        }) {
                            Icon(
                                imageVector = if (keyVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                KeyStrengthMeter(keyText)
            }
        }

        Spacer(Modifier.height(10.dp))

        val keyBased = secMode == "KEY" || secMode == "QR"
        val encryptionLocked = SecurityMode.encryptionForced(secMode, multicastActive)
        val encryptionOn = (encryptionEnabled || encryptionLocked) && keyBased

        ExpressiveToggleTile(
            icon = if (keyBased) Icons.Outlined.EnhancedEncryption else Icons.Outlined.LockOpen,
            activeIcon = Icons.Filled.EnhancedEncryption,
            title = stringResource(R.string.settings_item_encryption_title),
            subtitle = stringResource(
                when {
                    encryptionLocked -> R.string.settings_item_encryption_locked_qr_multicast
                    keyBased -> R.string.settings_item_encryption_desc
                    else -> R.string.settings_item_encryption_needs_key
                }
            ),
            checked = encryptionOn,
            enabled = keyBased && !encryptionLocked,
            accent = accent,
            onCheckedChange = onEncryptionChange
        )

        AnimatedVisibility(
            visible = encryptionOn,
            enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(240, delayMillis = 60)),
            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
        ) {
            Column {
                Spacer(Modifier.height(10.dp))
                EncryptionNoticeCard(accent = accent)
            }
        }
        }
    }
}

@Composable
private fun EncryptionNoticeCard(accent: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(accent.copy(alpha = 0.14f))
            .padding(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = accent
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.encryption_notice_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Black,
                color = accent
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.encryption_notice_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ExpressiveClientOptionsSection(
    sendMicrophone: Boolean,
    accent: Color,
    onSendMicrophoneChange: (Boolean) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.client_options_title), accent)
        ExpressiveToggleTile(
            icon = Icons.Outlined.MicOff,
            activeIcon = Icons.Filled.Mic,
            title = stringResource(R.string.send_mic_to_server_title),
            subtitle = stringResource(R.string.send_mic_to_server_subtitle),
            checked = sendMicrophone,
            accent = accent,
            onCheckedChange = onSendMicrophoneChange
        )
    }
}

@Composable
fun ExpressiveUsbSection(
    isServer: Boolean,
    enabled: Boolean,
    linkState: UsbLink.State,
    accent: Color,
    onEnabledChange: (Boolean) -> Unit,
    onOpenTetherSettings: () -> Unit,
    folded: Boolean = false,
    // WFAS v3: with USB on the cable is the only way, and the section says so.
    v3: Boolean = false
) {
    if (folded) {
        // With v3 the cable is one more way in, folded with the others. The
        // one line of the header says the thing people ask: it works with v3 too.
        Disclosure(
            key = "home.usb",
            icon = Icons.Outlined.Usb,
            title = stringResource(R.string.usb_section_title),
            detail = stringResource(R.string.usb_v3_detail),
            badge = if (enabled) stringResource(R.string.usb_v3_on) else null
        ) {
            UsbBody(isServer, enabled, linkState, accent, onEnabledChange, onOpenTetherSettings, v3)
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.usb_section_title), accent)
        UsbBody(isServer, enabled, linkState, accent, onEnabledChange, onOpenTetherSettings, v3)
    }
}

@Composable
private fun UsbBody(
    isServer: Boolean,
    enabled: Boolean,
    linkState: UsbLink.State,
    accent: Color,
    onEnabledChange: (Boolean) -> Unit,
    onOpenTetherSettings: () -> Unit,
    v3: Boolean = false
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ExpressiveToggleTile(
            icon = Icons.Outlined.Usb,
            activeIcon = Icons.Filled.Usb,
            title = stringResource(
                if (isServer) R.string.usb_tile_send_title else R.string.usb_tile_receive_title
            ),
            subtitle = stringResource(
                if (isServer) R.string.usb_tile_send_subtitle else R.string.usb_tile_receive_subtitle
            ),
            checked = enabled,
            accent = accent,
            onCheckedChange = onEnabledChange
        )

        AnimatedVisibility(
            visible = enabled,
            enter = expandVertically(tween(280, easing = FastOutSlowInEasing)) + fadeIn(tween(240, delayMillis = 60)),
            exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
        ) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                ExpressiveUsbStatusCard(
                    linkState = linkState,
                    accent = accent,
                    onOpenTetherSettings = onOpenTetherSettings
                )
            }
        }
    }
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveUsbStatusCard(
    linkState: UsbLink.State,
    accent: Color,
    onOpenTetherSettings: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val ready = linkState.isReady
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val corner by animateDpAsState(
        targetValue = when {
            pressed -> 14.dp
            ready -> 30.dp
            else -> 24.dp
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "UsbCardCorner"
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "UsbCardScale"
    )
    val container by animateColorAsState(
        targetValue = if (ready) accent.copy(alpha = 0.16f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "UsbCardContainer"
    )
    val titleColor by animateColorAsState(
        targetValue = if (ready) accent else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "UsbCardTitle"
    )

    val rowModifier = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(RoundedCornerShape(corner))
        .background(container)
        .let {
            if (ready) it
            else it.clickable(interactionSource = interaction, indication = null) {
                haptics.confirm()
                onOpenTetherSettings()
            }
        }
        .padding(16.dp)

    Row(modifier = rowModifier, verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center) {
            if (!ready) {
                LoadingIndicator(
                    modifier = Modifier.size(52.dp),
                    color = accent.copy(alpha = 0.45f)
                )
            }
            MorphIconBadge(
                icon = if (ready) Icons.Filled.Usb else Icons.Outlined.Usb,
                active = ready,
                activeColor = accent,
                idleColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentActive = MaterialTheme.colorScheme.surfaceContainerLowest,
                contentIdle = MaterialTheme.colorScheme.onSurfaceVariant,
                size = 44.dp
            )
        }

        Spacer(Modifier.width(16.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = when (linkState.stage) {
                    UsbLink.Stage.READY -> stringResource(R.string.usb_status_ready_short)
                    UsbLink.Stage.CABLE_NO_TETHER -> stringResource(R.string.usb_status_cable_no_tether)
                    else -> stringResource(R.string.usb_status_no_cable)
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (ready) {
                Text(
                    text = "${linkState.displayName ?: "usb"}  ·  ${linkState.localAddress ?: "-"}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = stringResource(
                    if (ready) R.string.usb_hint_ready else R.string.usb_action_open_tethering
                ).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.sp,
                fontWeight = if (ready) FontWeight.Normal else FontWeight.Black,
                color = if (ready) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!ready) {
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.usb_action_open_tethering),
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.surfaceContainerLowest
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveDiscoverySection(
    devices: Map<String, ServerInfo>,
    accent: Color,
    onConnect: (ServerInfo) -> Unit,
    onRefresh: () -> Unit,
    // With WFAS v3 on, only v2 servers announce themselves: they get the badge.
    legacy: Boolean = false
) {
    val haptics = rememberAppHaptics()

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            label = stringResource(if (legacy) R.string.w3_legacy_title else R.string.nearby_devices_title),
            accent = accent,
            trailing = {
                if (devices.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = devices.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Black,
                            color = accent
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                }
                var refreshTurns by remember { mutableStateOf(0) }
                val refreshRotation by animateFloatAsState(
                    targetValue = refreshTurns * 360f,
                    animationSpec = tween(600, easing = FastOutSlowInEasing),
                    label = "RefreshSpin"
                )
                FilledTonalIconButton(
                    onClick = {
                        haptics.tap()
                        refreshTurns++
                        onRefresh()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.refresh_button_description),
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = refreshRotation }
                    )
                }
            }
        )

        AnimatedContent(
            targetState = devices.isEmpty(),
            transitionSpec = {
                (fadeIn(tween(260, delayMillis = 60)) + scaleIn(initialScale = 0.94f))
                    .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.94f))
            },
            label = "DiscoveryContent"
        ) { empty ->
            if (empty) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LoadingIndicator(
                        modifier = Modifier.size(52.dp),
                        color = accent
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = stringResource(R.string.searching_indicator_text),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.searching_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    devices.forEach { (hostname, info) ->
                        ExpressiveDeviceRow(
                            info = info,
                            hostname = info.hostname.ifBlank { hostname },
                            accent = accent,
                            onConnect = { onConnect(info) },
                            legacyBadge = legacy
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveDeviceRow(
    info: ServerInfo,
    hostname: String,
    accent: Color,
    onConnect: () -> Unit,
    legacyBadge: Boolean = false
) {
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val corner by animateDpAsState(
        targetValue = if (pressed) 14.dp else 28.dp,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "DeviceCorner"
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "DeviceScale"
    )

    val shape = remember(info.ip) {
        val pool = listOf(
            MaterialShapes.Cookie7Sided,
            MaterialShapes.Clover4Leaf,
            MaterialShapes.Sunny,
            MaterialShapes.Gem,
            MaterialShapes.Pentagon,
            MaterialShapes.Flower
        )
        pool[(info.ip.hashCode() and 0x7fffffff) % pool.size]
    }
    val avatarMorph = remember(shape) { Morph(shape, shape) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.confirm()
                onConnect()
            }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(MorphOutlineShape(avatarMorph, 1f))
                .background(accent.copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when {
                    info.viaUsb -> Icons.Filled.Usb
                    info.isMulticast -> Icons.Outlined.Groups
                    else -> Icons.Outlined.Person
                },
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = accent
            )
        }

        Spacer(Modifier.width(16.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val title = hostname.ifBlank { info.ip }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (legacyBadge) {
                    V2Badge()
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = NetAddr.hostPort(info.ip, info.port),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildList {
                    if (info.viaUsb) add(stringResource(R.string.usb_device_transport).uppercase())
                    add(
                        stringResource(
                            if (info.isMulticast) R.string.mode_multicast else R.string.mode_unicast
                        ).uppercase()
                    )
                    info.audioFormat?.let { add(it.describe()) }
                }.joinToString("  ·  "),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.sp,
                color = if (info.viaUsb) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (info.viaUsb) FontWeight.Bold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            DeviceBadges(
                securityMode = info.securityMode,
                encrypted = info.encrypted,
                serverSendsMic = info.serverSendsMic,
                serverWantsMic = info.serverWantsMic,
                viaUsb = info.viaUsb
            )
        }

        Spacer(Modifier.width(12.dp))

        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = stringResource(R.string.connect_button_description),
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.surfaceContainerLowest
            )
        }
    }
}
