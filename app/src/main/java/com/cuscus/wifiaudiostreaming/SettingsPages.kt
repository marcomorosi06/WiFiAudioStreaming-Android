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

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.cuscus.wifiaudiostreaming.data.AppSettings
import java.text.Normalizer

/*
 * The settings, split into pages: a first page with the pages and what each
 * is set to now (the older devices' page only while WFAS v3 is on), a search over every setting, then one page per
 * subject. On a phone a page slides in over the list and back returns to it;
 * on a wide screen (840 dp and more, a tablet or an unfolded phone) the list
 * stays on the left and the page open sits beside it. A result of the search
 * opens its page and brings its group into view, which then flashes.
 */

/** The pages the settings are split into, in the order of the list. */
enum class SettingsPage(
    val icon: ImageVector,
    val shape: RoundedPolygon,
    val title: Int,
    val subtitle: Int,
    /** Whether the page opens with a picture (SettingsArt.kt). */
    val art: Boolean = true,
) {
    AUDIO(Icons.Rounded.GraphicEq, MaterialShapes.Cookie9Sided, R.string.settings_page_audio, R.string.settings_page_audio_desc),
    CONNECTION(Icons.Rounded.SettingsInputAntenna, MaterialShapes.Gem, R.string.settings_page_connection, R.string.settings_page_connection_desc),
    PROTOCOLS(Icons.Rounded.Hub, MaterialShapes.Clover4Leaf, R.string.settings_page_protocols, R.string.settings_page_protocols_desc),
    APPEARANCE(Icons.Rounded.Palette, MaterialShapes.Flower, R.string.settings_page_appearance, R.string.settings_page_appearance_desc),
    SHORTCUTS(Icons.Rounded.Bolt, MaterialShapes.SoftBurst, R.string.settings_page_shortcuts, R.string.settings_page_shortcuts_desc),
    LEGACY(Icons.Rounded.History, MaterialShapes.Cookie4Sided, R.string.home_legacy_title, R.string.settings_page_legacy_desc),
    ABOUT(Icons.Rounded.Info, MaterialShapes.Sunny, R.string.settings_page_about, R.string.settings_page_about_desc),
}

/** The pages to list: the one of the older devices only while WFAS v3 is the protocol (with v2 its settings are on the others). */
fun settingsPagesFor(settings: AppSettings): List<SettingsPage> =
    SettingsPage.entries.filter { it != SettingsPage.LEGACY || Wfas3Settings.isV3(settings) }

/** The colours of a page's badge, the same on the list and on the page. */
@Composable
fun settingsPageTone(page: SettingsPage): Tone {
    val scheme = MaterialTheme.colorScheme
    return when (page) {
        SettingsPage.AUDIO -> Tone(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary)
        SettingsPage.CONNECTION -> Tone(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.secondary)
        SettingsPage.PROTOCOLS -> Tone(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary)
        SettingsPage.APPEARANCE -> Tone(scheme.primary, scheme.onPrimary, scheme.primary)
        SettingsPage.SHORTCUTS -> Tone(scheme.secondary, scheme.onSecondary, scheme.secondary)
        SettingsPage.LEGACY -> Tone(scheme.surfaceContainerHighest, scheme.onSurfaceVariant, scheme.outline)
        SettingsPage.ABOUT -> Tone(scheme.inverseSurface, scheme.inverseOnSurface, scheme.outline)
    }
}

/** The group a search result asked to show, until it has been shown. */
@Stable
class SettingsFocus {
    var key by mutableStateOf<String?>(null)
}

/** The focus of the page being shown: SettingsGroupCard looks for its own key in it. */
val LocalSettingsFocus = staticCompositionLocalOf<SettingsFocus?> { null }

/** One setting the search can find: its [title], its page and the group it sits in. */
class SettingsHit(val title: String, val page: SettingsPage, val group: String, val groupTitle: String)

/** Lower case, without accents: a search without accents finds the words that have them. */
private fun fold(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

/** A group of a page for the search: its key (SettingsGroupCard's focusKey), title and rows. */
private class IndexGroup(val page: SettingsPage, val key: String, val title: Int, val rows: List<Int>)

/** Every setting of every page, as the search reads them. */
@Composable
private fun settingsIndex(settings: AppSettings): List<SettingsHit> {
    val groups = buildList {
        add(IndexGroup(SettingsPage.AUDIO, "sources", R.string.settings_group_audio_sources, listOf(
            R.string.settings_item_internal_audio_title, R.string.settings_item_mute_render_title, R.string.settings_item_mic_title)))
        add(IndexGroup(SettingsPage.AUDIO, "quality", R.string.settings_group_audio, listOf(
            R.string.settings_item_sample_rate_title, R.string.settings_item_channels_title,
            R.string.settings_item_latency_title, R.string.settings_item_packet_size_title)))
        add(IndexGroup(SettingsPage.CONNECTION, "protocol", R.string.w3_protocol_section, listOf(
            R.string.w3_v3_title, R.string.w3_v2_title, R.string.w3_device_name, R.string.w3_paired_title)))
        add(IndexGroup(SettingsPage.CONNECTION, "network", R.string.settings_group_network, listOf(
            R.string.settings_item_network_interface_title, R.string.main_audio_port_title,
            R.string.client_mic_port_title, R.string.vpn_note_title)))
        add(IndexGroup(SettingsPage.CONNECTION, "autoconnect", R.string.auto_connect_priorities_title, listOf(R.string.auto_connect_switch_title)))
        add(IndexGroup(SettingsPage.CONNECTION, "usb", R.string.settings_group_usb, listOf(
            R.string.settings_item_usb_mode_title, R.string.settings_item_usb_latency_title)))
        add(IndexGroup(SettingsPage.PROTOCOLS, "server", R.string.settings_group_server_protocols, listOf(
            R.string.settings_item_wfas_title, R.string.settings_item_wfas_mode_title, R.string.settings_item_persist_title,
            R.string.settings_item_rtp_title, R.string.settings_item_rtp_port_title,
            R.string.settings_item_http_title, R.string.settings_item_http_port_title, R.string.settings_item_http_lan_title,
            R.string.settings_item_dlna_title, R.string.settings_item_dlna_port_title,
            R.string.settings_item_snapcast_title, R.string.settings_item_snapcast_port_title,
            R.string.settings_item_snapcast_control_port_title, R.string.settings_item_snapcast_codec_title,
            R.string.settings_item_snapcast_chunk_title)))
        add(IndexGroup(SettingsPage.APPEARANCE, "look", R.string.settings_group_look, listOf(
            R.string.settings_item_dynamic_color_title, R.string.settings_item_monochrome_title, R.string.settings_item_calm_motion_title,
            R.string.settings_item_background_spectrum_title, R.string.settings_item_spectrum_style_title,
            R.string.settings_item_spectrum_groove_title, R.string.settings_item_spectrum_blackout_only_title,
            R.string.settings_item_blackout_outlined_title)))
        add(IndexGroup(SettingsPage.APPEARANCE, "feedback", R.string.settings_group_feedback, listOf(
            R.string.settings_item_connection_sound_title, R.string.settings_item_disconnection_sound_title,
            R.string.settings_item_haptics_title)))
        add(IndexGroup(SettingsPage.SHORTCUTS, "v3access", R.string.v3_settings_group, listOf(
            R.string.v3_settings_add_last, R.string.v3_tile_last, R.string.v3_settings_pair_tiles,
            R.string.v3_widget_title, R.string.v3_settings_shortcuts)))
        add(IndexGroup(SettingsPage.SHORTCUTS, "tile", R.string.settings_tile_title, listOf(R.string.settings_tile_ip_label)))
        add(IndexGroup(SettingsPage.SHORTCUTS, "automation", R.string.settings_group_automation, listOf(R.string.settings_item_scripting_title)))
        add(IndexGroup(SettingsPage.ABOUT, "updates", R.string.settings_group_updates, listOf(
            R.string.settings_item_auto_update_title, R.string.settings_item_check_update_title)))
        add(IndexGroup(SettingsPage.ABOUT, "developer", R.string.settings_group_developer,
            if (settings.developerMode) listOf(R.string.settings_item_developer_title, R.string.settings_item_logcat_title, R.string.nr_title)
            else listOf(R.string.settings_item_developer_title, R.string.settings_item_logcat_title)))
        if (Wfas3Settings.isV3(settings)) {
            add(IndexGroup(SettingsPage.LEGACY, "legacy", R.string.home_legacy_title, listOf(
                R.string.main_audio_port_title, R.string.client_mic_port_title, R.string.settings_item_packet_size_title)))
        }
        add(IndexGroup(SettingsPage.ABOUT, "licence", R.string.about_group_licence, listOf(
            R.string.license_info_title, R.string.license_read_full_title, R.string.licenses_open_source)))
        add(IndexGroup(SettingsPage.ABOUT, "project", R.string.about_group_project, listOf(
            R.string.about_source_title, R.string.source_code_android, R.string.source_code_desktop,
            R.string.source_code_protocol, R.string.support_kofi_title, R.string.settings_item_show_donation_title)))
        add(IndexGroup(SettingsPage.ABOUT, "help", R.string.about_group_help, listOf(R.string.settings_item_show_intro_title, R.string.settings_item_security_notice_title)))    }
    return groups.flatMap { g ->
        val groupTitle = stringResource(g.title)
        listOf(SettingsHit(groupTitle, g.page, g.key, groupTitle)) +
            g.rows.map { SettingsHit(stringResource(it), g.page, g.key, groupTitle) }
    }
}

/** What a page is set to now, in a few words, for its row on the list. */
@Composable
private fun pageSummary(page: SettingsPage, settings: AppSettings, versionName: String): String = when (page) {
    SettingsPage.AUDIO -> {
        val sources = stringResource(
            when {
                settings.streamInternal && settings.streamMic -> R.string.settings_summary_sources_both
                settings.streamInternal -> R.string.settings_summary_sources_internal
                settings.streamMic -> R.string.settings_summary_sources_mic
                else -> R.string.settings_summary_sources_none
            }
        )
        val rate = "%.1f kHz".format(java.util.Locale.ROOT, settings.sampleRate / 1000f).replace(".0 ", " ")
        val channels = stringResource(if (settings.channelConfig.equals("MONO", ignoreCase = true)) R.string.settings_option_mono else R.string.settings_option_stereo)
        listOf(sources, rate, channels).joinToString(", ")
    }
    SettingsPage.CONNECTION -> buildList {
        add(if (Wfas3Settings.isV3(settings)) "WFAS v3" else "WFAS v2")
        add(stringResource(if (settings.autoConnectEnabled) R.string.settings_summary_autoconnect_on else R.string.settings_summary_autoconnect_off))
        if (settings.usbModeEnabled) add(stringResource(R.string.settings_summary_usb))
    }.joinToString(", ")
    SettingsPage.PROTOCOLS -> {
        val on = buildList {
            if (settings.wfasMode != WfasPolicy.MODE_OFF) add("WFAS")
            if (settings.httpEnabled) add("HTTP")
            if (settings.rtpEnabled) add("RTP")
            if (settings.dlnaEnabled) add("DLNA")
            if (settings.snapcastEnabled) add("Snapcast")
        }
        if (on.isEmpty()) stringResource(R.string.settings_summary_protocols_none) else on.joinToString(", ")
    }
    SettingsPage.APPEARANCE -> buildList {
        val wallpaper = settings.dynamicColor && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        add(stringResource(when {
            settings.monochrome -> R.string.settings_item_monochrome_title
            wallpaper -> R.string.settings_summary_colours_wallpaper
            else -> R.string.settings_summary_colours_app
        }))
        if (settings.calmMotion || LocalSystemCalmMotion.current) add(stringResource(R.string.settings_summary_calm))
        if (!settings.hapticsEnabled) add(stringResource(R.string.settings_summary_no_vibration))
    }.joinToString(", ")
    SettingsPage.SHORTCUTS -> stringResource(if (settings.automationEnabled) R.string.settings_summary_automation_on else R.string.settings_summary_automation_off)
    SettingsPage.LEGACY -> stringResource(R.string.settings_summary_legacy, settings.streamingPort, settings.micPort)
    SettingsPage.ABOUT -> stringResource(R.string.settings_summary_about, versionName)
}

/**
 * The settings: the list of pages (with the search) and the page open. On a
 * wide screen both side by side. [content] draws a page's groups.
 */
@Composable
fun SettingsNavigator(
    settings: AppSettings,
    versionName: String,
    onClose: () -> Unit,
    onTitleClick: () -> Unit,
    /** False while a screen opened from a page (the automation one) is over it and takes back. */
    backEnabled: Boolean = true,
    content: @Composable ColumnScope.(SettingsPage) -> Unit,
) {
    // The springs are read here: the transition lambdas are not composable.
    val spatial = Motion.defaultSpatial<IntOffset>()
    var openName by rememberSaveable { mutableStateOf<String?>(null) }
    // Kept here, so the search is still there when back returns to the list.
    var query by rememberSaveable { mutableStateOf("") }
    val pages = settingsPagesFor(settings)
    // A page that is no longer listed (the older devices' one after a switch to v2) closes.
    val open = openName?.let { name -> pages.firstOrNull { it.name == name } }
    val focus = remember { SettingsFocus() }
    val openPage: (SettingsPage, String?) -> Unit = { page, group ->
        focus.key = group
        openName = page.name
    }
    // The settings cover the home screen: the old Scaffold gave them this background.
    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 840.dp
        if (wide) {
            val shown = open ?: SettingsPage.AUDIO
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.width(400.dp).fillMaxHeight()) {
                    SettingsHome(settings, versionName, query, { query = it }, selected = shown, onOpen = openPage, onBack = onClose, onTitleClick = onTitleClick)
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = shown,
                        transitionSpec = { fadeIn(Motion.defaultEffects()) togetherWith fadeOut(Motion.fastEffects()) },
                        label = "settingsPane",
                    ) { page ->
                        CompositionLocalProviderFocus(focus) {
                            SettingsPageScreen(page, settings, onBack = null, content = content)
                        }
                    }
                }
            }
        } else {
            BackHandler(enabled = backEnabled && open != null) { openName = null }
            AnimatedContent(
                targetState = open,
                transitionSpec = {
                    if (targetState != null) {
                        (slideInHorizontally(spatial) { it / 3 } + fadeIn(Motion.defaultEffects())) togetherWith
                            (slideOutHorizontally(spatial) { -it / 6 } + fadeOut(Motion.fastEffects()))
                    } else {
                        (slideInHorizontally(spatial) { -it / 6 } + fadeIn(Motion.defaultEffects())) togetherWith
                            (slideOutHorizontally(spatial) { it / 3 } + fadeOut(Motion.fastEffects()))
                    }
                },
                label = "settingsPage",
            ) { page ->
                if (page == null) {
                    SettingsHome(settings, versionName, query, { query = it }, selected = null, onOpen = openPage, onBack = onClose, onTitleClick = onTitleClick)
                } else {
                    CompositionLocalProviderFocus(focus) {
                        SettingsPageScreen(page, settings, onBack = { openName = null }, content = content)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompositionLocalProviderFocus(focus: SettingsFocus, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalSettingsFocus provides focus, content = content)
}

/**
 * The frame of a settings screen: a bar with back (when [onBack] is given)
 * and, once the page has scrolled, its [title]; then [content], scrolling.
 */
@Composable
private fun SettingsFrame(
    title: String,
    onBack: (() -> Unit)?,
    scroll: ScrollState,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haptics = rememberAppHaptics()
    val scrolled by remember { derivedStateOf { scroll.value > 160 } }
    val barColor by animateColorAsState(
        if (scrolled) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background,
        Motion.defaultEffects(),
        label = "settingsBar",
    )
    val titleIn by animateFloatAsState(if (scrolled) 1f else 0f, Motion.defaultSpatial(), label = "settingsBarTitle")
    // Each screen has its own background too: while one slides over the other
    // the one behind must not show through.
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = barColor, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    FilledTonalIconButton(onClick = { haptics.tap(); onBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back_button_description))
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.graphicsLayer {
                        alpha = titleIn.coerceIn(0f, 1f)
                        translationY = (1f - titleIn) * 24f
                    },
                )
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .imePadding()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            content = content,
        )
    }
}

/** The first page: the title, the search, the six pages with what they are set to, the version. */
@Composable
private fun SettingsHome(
    settings: AppSettings,
    versionName: String,
    query: String,
    onQuery: (String) -> Unit,
    selected: SettingsPage?,
    onOpen: (SettingsPage, String?) -> Unit,
    onBack: () -> Unit,
    onTitleClick: () -> Unit,
) {
    val scroll = rememberScrollState()
    val focusManager = LocalFocusManager.current
    SettingsFrame(title = stringResource(R.string.settings_title), onBack = onBack, scroll = scroll) {
        SettingsPageHeader(
            title = stringResource(R.string.settings_title),
            subtitle = stringResource(R.string.settings_subtitle),
            icon = Icons.Rounded.Tune,
            shape = MaterialShapes.Cookie12Sided,
            tone = Tone(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.primary),
            onTitleClick = onTitleClick,
        )
        SettingsSearchField(query = query, onQuery = onQuery)
        val needle = fold(query.trim())
        if (needle.isEmpty()) {
            val pages = settingsPagesFor(settings)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                pages.forEachIndexed { index, page ->
                    SettingsNavRow(
                        shape = settingsGroupShape(index, pages.size),
                        icon = page.icon,
                        badge = page.shape,
                        tone = settingsPageTone(page),
                        title = stringResource(page.title),
                        summary = pageSummary(page, settings, versionName),
                        selected = page == selected,
                        onClick = { onOpen(page, null) },
                    )
                }
            }
        } else {
            val index = settingsIndex(settings)
            val hits = remember(needle, index) {
                index.filter { fold(it.title).contains(needle) }
                    .distinctBy { it.title to it.group }
                    .take(40)
            }
            if (hits.isEmpty()) {
                Text(
                    stringResource(R.string.settings_search_none, query.trim()),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    hits.forEachIndexed { i, hit ->
                        val pageTitle = stringResource(hit.page.title)
                        SettingsNavRow(
                            shape = settingsGroupShape(i, hits.size),
                            icon = hit.page.icon,
                            badge = hit.page.shape,
                            tone = settingsPageTone(hit.page),
                            title = hit.title,
                            summary = if (hit.title == hit.groupTitle) pageTitle else "$pageTitle, ${hit.groupTitle}",
                            onClick = {
                                focusManager.clearFocus()
                                onOpen(hit.page, hit.group)
                            },
                        )
                    }
                }
            }
        }
        Text(
            "${stringResource(R.string.app_version_label)} $versionName",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

/** The search: a pill with a magnifier, and a cross that empties it. */
@Composable
private fun SettingsSearchField(query: String, onQuery: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    TextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.settings_search_hint)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.settings_search_clear))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = scheme.surfaceContainerHigh,
            unfocusedContainerColor = scheme.surfaceContainerHigh,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
    )
}

/** One page: its header, its picture and its groups; back returns to the list ([onBack] null: no back). */
@Composable
private fun SettingsPageScreen(
    page: SettingsPage,
    settings: AppSettings,
    onBack: (() -> Unit)?,
    content: @Composable ColumnScope.(SettingsPage) -> Unit,
) {
    val scroll = rememberScrollState()
    SettingsFrame(title = stringResource(page.title), onBack = onBack, scroll = scroll) {
        SettingsPageHeader(
            title = stringResource(page.title),
            subtitle = stringResource(page.subtitle),
            icon = page.icon,
            shape = page.shape,
            tone = settingsPageTone(page),
        )
        if (page.art) SettingsPageArt(page, settings)
        content(page)
    }
}
