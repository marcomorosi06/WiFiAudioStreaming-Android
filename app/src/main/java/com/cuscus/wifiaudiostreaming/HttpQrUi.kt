/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 */

package com.cuscus.wifiaudiostreaming

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.delay

/**
 * The address a browser opens to listen to the HTTP stream.
 * IPv6 literals go in brackets, without the zone (browsers do not accept it).
 */
internal fun httpListenUrl(ip: String, port: Int): String =
    if (ip.contains(':')) "http://[${ip.substringBefore('%')}]:$port" else "http://$ip:$port"

/**
 * The host of the HTTP link. With [preferLan] it is the address on Wi-Fi, the
 * hotspot or Ethernet, the one other devices reach, even while a VPN is on;
 * without such a network, or without [preferLan], it is [localIp].
 */
@Composable
internal fun rememberHttpHost(localIp: String, preferLan: Boolean): String =
    remember(localIp, preferLan) {
        if (preferLan) NetworkManager.getLanIpv4Address() ?: localIp else localIp
    }

/**
 * A QR code that opens the HTTP stream in any browser: listeners on the same
 * network scan it with the camera, with no app to install and no address to
 * type. The code carries only the address, never a key.
 *
 * Tapping the code switches to a plain black and white version, easier for
 * old cameras and dim rooms. The screen stays on while the code is shown.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HttpQrDialog(url: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = rememberAppHaptics()
    val scheme = MaterialTheme.colorScheme
    var plain by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    // Listeners scan from a distance: the code must not disappear mid-scan.
    val view = LocalView.current
    DisposableEffect(view) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }

    if (copied) {
        LaunchedEffect(Unit) {
            delay(2000)
            copied = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(36.dp),
            color = scheme.surfaceContainerLow,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.http_qr_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.5).sp,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurface
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.http_qr_body),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariant
                )

                Spacer(Modifier.height(20.dp))

                HttpQrHero(
                    url = url,
                    plain = plain,
                    onTogglePlain = {
                        haptics.toggle(!plain)
                        plain = !plain
                    }
                )

                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Contrast,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = stringResource(R.string.http_qr_tap_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(18.dp))

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = scheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = url,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        color = scheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.http_qr_network_note),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariant
                )

                Spacer(Modifier.height(22.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ExpressiveDialogButton(
                        label = if (copied) stringResource(R.string.copied) else stringResource(R.string.copy_url),
                        icon = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                        container = scheme.secondaryContainer,
                        content = scheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        haptics.confirm()
                        clipboard.setText(AnnotatedString(url))
                        copied = true
                    }
                    ExpressiveDialogButton(
                        label = stringResource(R.string.http_qr_share),
                        icon = Icons.Outlined.Share,
                        container = scheme.tertiaryContainer,
                        content = scheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        haptics.tap()
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, url)
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, null)) }
                    }
                }

                Spacer(Modifier.height(10.dp))

                ExpressiveDialogButton(
                    label = stringResource(R.string.http_qr_done),
                    icon = null,
                    container = scheme.primary,
                    content = scheme.onPrimary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    haptics.tap()
                    onDismiss()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HttpQrHero(url: String, plain: Boolean, onTogglePlain: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val plate = if (plain) Color.White else lerp(scheme.secondaryContainer, Color.White, 0.93f)

    val palette = remember(scheme) {
        listOf(
            scheme.primary,
            scheme.secondary,
            scheme.tertiary,
            scheme.onPrimaryContainer,
            scheme.onSecondaryContainer,
            scheme.onTertiaryContainer
        )
    }
    val moduleShapes = remember {
        listOf(
            MaterialShapes.Circle,
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Clover4Leaf,
            MaterialShapes.Sunny,
            MaterialShapes.Pentagon,
            MaterialShapes.Diamond,
            MaterialShapes.PuffyDiamond
        )
    }

    // The halo grows into its shape when the dialog opens, then keeps breathing.
    val entry = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        entry.animateTo(
            1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }
    val haloMorph = remember { Morph(MaterialShapes.Cookie12Sided, MaterialShapes.Flower) }
    val infinite = rememberInfiniteTransition(label = "HttpQrHalo")
    val haloProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(9000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "HttpQrHaloMorph"
    )
    val haloSpin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(48000)),
        label = "HttpQrHaloSpin"
    )

    val plateCorner by animateDpAsState(
        targetValue = if (plain) 20.dp else 48.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "HttpQrPlateCorner"
    )

    Box(modifier = Modifier.size(288.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(284.dp)
                .graphicsLayer {
                    rotationZ = haloSpin
                    scaleX = entry.value
                    scaleY = entry.value
                }
                .clip(MorphOutlineShape(haloMorph, haloProgress))
                .background(scheme.secondary.copy(alpha = if (plain) 0.08f else 0.16f))
        )

        Box(
            modifier = Modifier
                .size(232.dp)
                .clip(RoundedCornerShape(plateCorner))
                .background(plate)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTogglePlain
                ),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = plain,
                transitionSpec = {
                    (fadeIn(tween(220)) + scaleIn(initialScale = 0.92f))
                        .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.92f))
                },
                label = "HttpQrStyle"
            ) { isPlain ->
                QrCodeCanvas(
                    content = url,
                    modifier = Modifier.size(196.dp),
                    shapes = if (isPlain) emptyList() else moduleShapes,
                    palette = palette,
                    ringColor = scheme.primary,
                    eyeColor = scheme.tertiary,
                    eyeShape = if (isPlain) null else MaterialShapes.Cookie6Sided,
                    plateColor = plate,
                    plain = isPlain,
                    minContrast = 5f,
                    animated = !isPlain,
                    quietZoneModules = if (isPlain) 2 else 0
                )
            }
        }
    }
}
