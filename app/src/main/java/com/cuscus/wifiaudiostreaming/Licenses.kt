package com.cuscus.wifiaudiostreaming

/*
 * Module: Licenses (Android)
 *
 * Settings > About > Open-source licences. The list is the folder licenses/ of
 * the assets, as licenses/files.txt names it: the build checks that file
 * against the folder (verifyLicenceCopies), so a text added there shows up
 * here with nothing else to change. README.txt comes first: it says which
 * text covers which component, with the versions. Nothing is fetched, the
 * screen works without any network.
 */

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

private const val LICENSES = "licenses"

/** The texts of licenses/, as files.txt lists them: README.txt first, then by path. */
internal fun licenceFiles(context: Context): List<String> =
    runCatching {
        context.assets.open("$LICENSES/files.txt").bufferedReader().use { r ->
            r.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && it != "files.txt" }
        }
    }.getOrDefault(emptyList())
        .sortedWith(compareBy<String>({ it != "README.txt" }, { it }))

internal fun readLicence(context: Context, file: String): String? =
    runCatching {
        context.assets.open("$LICENSES/$file").use { it.readBytes().toString(Charsets.UTF_8) }
    }.getOrNull()

/** "kotlinx-coroutines/NOTICE.txt" -> ("kotlinx-coroutines", "NOTICE.txt"). */
private fun splitPath(file: String): Pair<String?, String> {
    val slash = file.lastIndexOf('/')
    return if (slash < 0) null to file else file.substring(0, slash) to file.substring(slash + 1)
}

/** The list of licence texts; one of them opens in [ExpressiveLongTextDialog]. */
@Composable
fun OpenSourceLicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val files = remember { licenceFiles(context) }
    var open by remember { mutableStateOf<String?>(null) }
    val accent = MaterialTheme.colorScheme.tertiary

    val shown = open
    if (shown != null) {
        val missing = stringResource(R.string.licenses_missing)
        val text = remember(shown) { readLicence(context, shown) ?: missing }
        val (folder, name) = splitPath(shown)
        ExpressiveLongTextDialog(
            icon = Icons.Outlined.Description,
            accent = accent,
            title = name,
            subtitle = folder ?: stringResource(R.string.licenses_dialog_title),
            body = text,
            dismissLabel = stringResource(R.string.licenses_back),
            onDismiss = { open = null }
        )
        return
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(36.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ExpressiveHeroBadge(size = 52.dp, accent = accent) {
                        Icon(Icons.Outlined.Gavel, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.licenses_dialog_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            stringResource(R.string.licenses_list_hint),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                if (files.isEmpty()) {
                    Text(
                        stringResource(R.string.licenses_missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp).clip(RoundedCornerShape(22.dp)),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(files, key = { it }) { file ->
                            val (folder, name) = splitPath(file)
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .clickable { haptics.tap(); open = file }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    folder ?: name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    if (folder == null && name == "README.txt") stringResource(R.string.licenses_readme_desc) else name,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                ExpressiveDialogButton(
                    label = stringResource(R.string.licenses_close),
                    icon = null,
                    container = accent,
                    content = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    haptics.tap()
                    onDismiss()
                }
            }
        }
    }
}
