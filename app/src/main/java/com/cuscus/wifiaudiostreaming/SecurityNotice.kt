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

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cuscus.wifiaudiostreaming.ui.theme.SettingsPageTitle
import com.cuscus.wifiaudiostreaming.ui.theme.SettingsRowTitle

/**
 * The security notice: WFAS v3 encrypts, but the encryption is experimental,
 * written by a student, and must be treated as not secure; no warranty, as in
 * the EUPL. It comes after the welcome screen and the changelog, on a first
 * install and on an update, and the app starts only once it is accepted.
 * Until then the WFAS v3 engine does not start either (Wfas3Android.ensure),
 * so tiles, widgets, shortcuts and automations cannot use it.
 *
 * Acceptance is kept in its own small preferences file, read synchronously
 * (the engine gate runs off the main thread, outside any composition). It is
 * left out of backups, so a restored phone shows the notice again.
 */
object SecurityNotice {
    /** Raise it when the text changes in substance: everyone sees it again. */
    const val VERSION = 1

    private const val PREFS = "security_notice"
    private const val KEY = "accepted_version"

    fun accepted(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 0) >= VERSION

    fun accept(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY, VERSION).commit()
    }
}

/**
 * The notice as a full screen. With [onAccept] it asks: accept starts the
 * app, [onDismiss] closes it. Without it (shown again from About) there is a
 * single Close button, calling [onDismiss].
 */
@Composable
fun SecurityNoticeScreen(onAccept: (() -> Unit)?, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    Surface(modifier = Modifier.fillMaxSize(), color = scheme.background) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                    MorphBadge(
                        from = MaterialShapes.Cookie9Sided,
                        to = MaterialShapes.Cookie9Sided,
                        morphed = false,
                        color = scheme.errorContainer,
                        modifier = Modifier.size(72.dp),
                    ) {
                        Icon(
                            Icons.Rounded.GppMaybe,
                            contentDescription = null,
                            tint = scheme.onErrorContainer,
                            modifier = Modifier.align(Alignment.Center).size(36.dp),
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        stringResource(R.string.security_notice_overline).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Black,
                        color = scheme.error,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.security_notice_title), style = SettingsPageTitle, color = scheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.security_notice_lead),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        NoticePoint(Icons.Rounded.Lock, R.string.security_notice_p1_title, R.string.security_notice_p1, scheme.secondaryContainer, scheme.onSecondaryContainer, top = true)
                        NoticePoint(Icons.Rounded.School, R.string.security_notice_p2_title, R.string.security_notice_p2, scheme.tertiaryContainer, scheme.onTertiaryContainer)
                        NoticePoint(Icons.Rounded.ReportProblem, R.string.security_notice_p3_title, R.string.security_notice_p3, scheme.errorContainer, scheme.onErrorContainer, strong = true)
                        NoticePoint(Icons.Rounded.Usb, R.string.security_notice_p4_title, R.string.security_notice_p4, scheme.primaryContainer, scheme.onPrimaryContainer)
                        NoticePoint(Icons.Rounded.Gavel, R.string.security_notice_p5_title, R.string.security_notice_p5, scheme.surfaceContainerHighest, scheme.onSurfaceVariant, bottom = true)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.security_notice_footer),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val wide = Modifier.widthIn(max = 560.dp).fillMaxWidth().height(56.dp)
                if (onAccept != null) {
                    Button(onClick = { haptics.confirm(); onAccept() }, shapes = ButtonDefaults.shapes(), modifier = wide) {
                        Text(stringResource(R.string.security_notice_accept), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = { haptics.reject(); onDismiss() }, shapes = ButtonDefaults.shapes(), modifier = wide) {
                        Text(stringResource(R.string.security_notice_decline))
                    }
                } else {
                    Button(onClick = { haptics.tap(); onDismiss() }, shapes = ButtonDefaults.shapes(), modifier = wide) {
                        Text(stringResource(R.string.security_notice_close), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** One point of the notice: a tinted glyph, a title and its text, on a slat of the group. */
@Composable
private fun NoticePoint(
    icon: ImageVector,
    title: Int,
    text: Int,
    container: Color,
    content: Color,
    strong: Boolean = false,
    top: Boolean = false,
    bottom: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val big = 24.dp
    val small = 6.dp
    val shape = RoundedCornerShape(
        topStart = if (top) big else small, topEnd = if (top) big else small,
        bottomStart = if (bottom) big else small, bottomEnd = if (bottom) big else small,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (strong) scheme.errorContainer.copy(alpha = 0.35f) else scheme.surfaceContainer, shape)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(40.dp).background(container, PolygonShape(MaterialShapes.Cookie6Sided)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(title),
                style = SettingsRowTitle,
                color = if (strong) scheme.error else scheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
    }
}
