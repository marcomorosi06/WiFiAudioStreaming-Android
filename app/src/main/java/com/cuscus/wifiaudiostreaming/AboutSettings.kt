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

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cuscus.wifiaudiostreaming.ui.theme.SettingsRowTitle

/*
 * The groups of the About page. Instead of a row per link, each group is a
 * few slats that say what something is, with the actions as buttons under
 * the words: the licence (read the EUPL, the open-source licences), the
 * project (the source code of the three repositories side by side: the two
 * apps and the WFAS protocol, v2 and v3; Ko-fi
 * and the support message again) and help. Who made the app and its version
 * are in the hero above (SettingsArt.kt).
 */

private const val EUPL_URL = "https://eupl.eu/"
private const val KOFI_URL = "https://ko-fi.com/marcomorosi"
private const val SOURCE_ANDROID = "https://github.com/marcomorosi06/WiFiAudioStreaming-Android/"
private const val SOURCE_DESKTOP = "https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop"
private const val SOURCE_PROTOCOL = "https://github.com/marcomorosi06/wfas-protocol"

/** The About page's groups. */
@Composable
fun AboutGroups(
    onShowLicences: () -> Unit,
    onShowOnboarding: () -> Unit,
    onShowDonation: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val open: (String) -> Unit = { url ->
        haptics.tap()
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    SettingsGroupCard(
        title = stringResource(R.string.about_group_licence),
        focusKey = "licence",
        icon = Icons.Outlined.VerifiedUser,
        hue = Hue.Neutral
    ) {
        AboutSlat(
            title = stringResource(R.string.license_info_title),
            text = stringResource(R.string.license_info_desc),
        ) {
            FilledTonalButton(onClick = { open(EUPL_URL) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.about_read_eupl), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(onClick = { haptics.tap(); onShowLicences() }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.about_third_party), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    SettingsGroupCard(
        title = stringResource(R.string.about_group_project),
        focusKey = "project",
        icon = Icons.Outlined.Code,
        hue = Hue.Primary
    ) {
        AboutSlat(
            title = stringResource(R.string.about_source_title),
            text = stringResource(R.string.about_source_desc),
        ) {
            FilledTonalButton(onClick = { open(SOURCE_ANDROID) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Text("Android", maxLines = 1)
            }
            FilledTonalButton(onClick = { open(SOURCE_DESKTOP) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Text("Desktop", maxLines = 1)
            }
            FilledTonalButton(onClick = { open(SOURCE_PROTOCOL) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Text("WFAS", maxLines = 1)
            }
        }
        AboutSlat(
            title = stringResource(R.string.support_kofi_title),
            text = stringResource(R.string.support_kofi_desc),
        ) {
            Button(onClick = { open(KOFI_URL) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Text("Ko-fi", maxLines = 1)
            }
            TextButton(onClick = { haptics.tap(); onShowDonation() }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.about_show_again), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    SettingsGroupCard(
        title = stringResource(R.string.about_group_help),
        focusKey = "help",
        icon = Icons.Outlined.HelpOutline,
        hue = Hue.Teal
    ) {
        SettingsClickableItem(
            title = stringResource(R.string.settings_item_show_intro_title),
            description = stringResource(R.string.settings_item_show_intro_desc),
            icon = Icons.Outlined.HelpOutline,
            onClick = onShowOnboarding
        )
        var notice by remember { mutableStateOf(false) }
        SettingsClickableItem(
            title = stringResource(R.string.settings_item_security_notice_title),
            description = stringResource(R.string.settings_item_security_notice_desc),
            icon = Icons.Outlined.GppMaybe,
            onClick = { notice = true }
        )
        if (notice) {
            // Shown again, to read: a single Close button.
            Dialog(
                onDismissRequest = { notice = false },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                SecurityNoticeScreen(onAccept = null, onDismiss = { notice = false })
            }
        }
    }
}

/** A slat of the About page: a [title], a short [text], and its actions in a row under them. */
@Composable
private fun AboutSlat(title: String, text: String, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    SettingsSlat {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(title, style = SettingsRowTitle)
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), content = actions)
        }
    }
}
