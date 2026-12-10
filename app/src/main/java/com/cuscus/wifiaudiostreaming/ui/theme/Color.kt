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
package com.cuscus.wifiaudiostreaming.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * The app's own palette, used when the wallpaper colours are off or not
 * available (before Android 12): the lavender of the launcher icon, where
 * WiFi Screen Streaming is blue. Material tonal roles built on the icon's
 * hue (HCT 301): primary at the icon's chroma (40), secondary the same hue
 * muted (18), tertiary a soft orchid (hue 325, chroma 30), the surfaces a
 * violet grey (chroma 10, variants 16) close to the icon's dark background.
 * The splash colours in res/values and res/values-night follow these roles.
 */
val PulseDark = darkColorScheme(
    primary = Color(0xFFD1BCFF),
    onPrimary = Color(0xFF382463),
    primaryContainer = Color(0xFF4F3B7B),
    onPrimaryContainer = Color(0xFFEADDFF),
    inversePrimary = Color(0xFF675395),
    secondary = Color(0xFFCDC2DE),
    onSecondary = Color(0xFF342D43),
    secondaryContainer = Color(0xFF4B435A),
    onSecondaryContainer = Color(0xFFE9DDFB),
    tertiary = Color(0xFFE3B9E7),
    onTertiary = Color(0xFF43254A),
    tertiaryContainer = Color(0xFF5C3B61),
    onTertiaryContainer = Color(0xFFFDD6FF),
    background = Color(0xFF15121C),
    onBackground = Color(0xFFE7E0EE),
    surface = Color(0xFF15121C),
    onSurface = Color(0xFFE7E0EE),
    surfaceVariant = Color(0xFF4A4358),
    onSurfaceVariant = Color(0xFFCCC2DB),
    surfaceContainerLowest = Color(0xFF100D16),
    surfaceContainerLow = Color(0xFF1D1A24),
    surfaceContainer = Color(0xFF211E28),
    surfaceContainerHigh = Color(0xFF2C2833),
    surfaceContainerHighest = Color(0xFF37333E),
    inverseSurface = Color(0xFFE7E0EE),
    inverseOnSurface = Color(0xFF332F3A),
    outline = Color(0xFF968DA4),
    outlineVariant = Color(0xFF4A4358),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

val PulseLight = lightColorScheme(
    primary = Color(0xFF675395),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF4F3B7B),
    inversePrimary = Color(0xFFD1BCFF),
    secondary = Color(0xFF635A73),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE9DDFB),
    onSecondaryContainer = Color(0xFF4B435A),
    tertiary = Color(0xFF75527A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFDD6FF),
    onTertiaryContainer = Color(0xFF5C3B61),
    background = Color(0xFFFEF7FF),
    onBackground = Color(0xFF1D1A24),
    surface = Color(0xFFFEF7FF),
    onSurface = Color(0xFF1D1A24),
    surfaceVariant = Color(0xFFE9DEF8),
    onSurfaceVariant = Color(0xFF4A4358),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9F1FF),
    surfaceContainer = Color(0xFFF3EBFA),
    surfaceContainerHigh = Color(0xFFEDE5F4),
    surfaceContainerHighest = Color(0xFFE7E0EE),
    inverseSurface = Color(0xFF332F3A),
    inverseOnSurface = Color(0xFFF6EEFD),
    outline = Color(0xFF7C738A),
    outlineVariant = Color(0xFFCCC2DB),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A)
)

/**
 * Black and white: only greys, with pure black (#000000) as the page of the
 * dark theme and pure white of the light one; the strong colour is white on
 * black (black on white), containers are steps of grey. It wins over the
 * wallpaper colours and over the app's palette. Errors stay red: they must
 * not be missed. Every colour and its "on" colour have a contrast of 7:1 or
 * more, outlines 4.5:1 on the page.
 */
val MonoDark = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF333333),
    onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF3A3A3A),
    secondary = Color(0xFFD4D4D4),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF2A2A2A),
    onSecondaryContainer = Color(0xFFEDEDED),
    tertiary = Color(0xFFBDBDBD),
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF242424),
    onTertiaryContainer = Color(0xFFE3E3E3),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1F1F1F),
    onSurfaceVariant = Color(0xFFBDBDBD),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0D0D0D),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1C1C1C),
    surfaceContainerHighest = Color(0xFF262626),
    inverseSurface = Color(0xFFEDEDED),
    inverseOnSurface = Color(0xFF141414),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF3D3D3D),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

val MonoLight = lightColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E0E0),
    onPrimaryContainer = Color(0xFF000000),
    inversePrimary = Color(0xFFD4D4D4),
    secondary = Color(0xFF3B3B3B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEBEBEB),
    onSecondaryContainer = Color(0xFF1A1A1A),
    tertiary = Color(0xFF575757),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF0F0F0),
    onTertiaryContainer = Color(0xFF1F1F1F),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFE6E6E6),
    onSurfaceVariant = Color(0xFF424242),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF0F0F0),
    surfaceContainerHigh = Color(0xFFEAEAEA),
    surfaceContainerHighest = Color(0xFFE2E2E2),
    inverseSurface = Color(0xFF1F1F1F),
    inverseOnSurface = Color(0xFFF2F2F2),
    outline = Color(0xFF707070),
    outlineVariant = Color(0xFFC4C4C4),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A)
)
