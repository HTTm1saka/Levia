// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.*
import org.leviamedia.core.*
import org.leviamedia.core.Strings
import org.leviamedia.local.*
import androidx.compose.material3.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext

@Composable
private fun Option(label: String, selected: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
    FilterChip(selected, click, label = { Text(label) }, enabled = enabled)
}

@Composable
internal fun ParserActions(workspace: Workspace, panel: Panel, strings: Strings) {
    val saved = workspace.queue.cookies(Website.DOUYIN) ?: return
    val updated by saved.updated.collectAsState()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (panel.selection?.url?.contains("/video/") == true)
            Option(strings[Label.SWITCH_PARSER]) { workspace.retryDouyin(web = !panel.options.webParser) }
        if (updated != null && !panel.options.useCookie)
            Option(strings[Label.USE_COOKIE]) { workspace.retryDouyin(cookie = true) }
        Option(strings[Label.RETRY]) { workspace.retryDouyin() }
    }
}

@Composable
internal fun BiliIdentity(workspace: Workspace, panel: Panel, strings: Strings) {
    val saved = workspace.queue.cookies(Website.BILIBILI) ?: return
    val updated by saved.updated.collectAsState()
    val active = panel.options.useCookie
    var login by remember(panel.selection) { mutableStateOf(false) }
    if (login) BiliLoginDialog(saved, strings, useNow = true, dismiss = { login = false }) {
        login = false
        workspace.biliIdentity(true)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (updated != null || active) {
            Option(strings[Label.ANONYMOUS], !active, !panel.submitting) {
                if (active) workspace.biliIdentity(false)
            }
            Option(strings[if (active) Label.USE_COOKIE else Label.BILI_COOKIE_BEST], active, updated != null && !panel.submitting) {
                if (!active || panel.problem != null) workspace.biliIdentity(true)
            }
        }
        if (updated == null || panel.problem == FailureCode.COOKIE_INVALID) {
            TextButton({ login = true }, enabled = !panel.submitting && !panel.useDefaults) {
                Text(strings[if (updated == null) Label.BILI_LOGIN else Label.BILI_RELOGIN])
            }
        }
    }
}

@Composable
private fun BiliCookieGuide(strings: Strings, close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(strings[Label.BILI_GUIDE_TITLE]) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(strings[Label.BILI_GUIDE_PRIVACY], color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium)
                for ((heading, body) in strings.biliCookieGuide(android = true)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(heading, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text(body, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(strings[Label.BILI_GUIDE_CLOSE]) } },
    )
}

@Composable
internal fun CookieSettings(workspace: Workspace, strings: Strings, site: Website, preset: SitePreset) {
    val saved = workspace.queue.cookies(site) ?: return
    val bili = site == Website.BILIBILI
    val updated by saved.updated.collectAsState()
    val scope = rememberCoroutineScope()
    var advanced by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(false) }
    var login by remember { mutableStateOf(false) }
    var raw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    fun change(block: () -> Unit) {
        scope.launch {
            error = withContext(Dispatchers.IO) { runCatching(block).isFailure }
        }
    }
    fun importFile(open: () -> java.io.InputStream) = change {
        val text = open().bufferedReader().use { reader ->
            buildString {
                while (true) {
                    val next = reader.read()
                    if (next < 0) break
                    require(length < 65536)
                    append(next.toChar())
                }
            }
        }
        saved.replace(text, true)
    }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFile { requireNotNull(context.contentResolver.openInputStream(uri)) }
    }
    if (!bili) {
        Option(strings[Label.PREFER_CLEAN], preset.preferClean) {
            workspace.preset(site, preset.copy(preferClean = !preset.preferClean))
        }
        Text(strings[Label.ALBUM_RULE])
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((label, template) in listOf(Label.DATE_NAME to "{download_date}", Label.TITLE_NAME to "{title}")) {
                Option(strings[label], preset.nameTemplate == template) {
                    workspace.preset(site, preset.copy(nameTemplate = template))
                }
            }
        }
    } else {
        if (login) BiliLoginDialog(saved, strings, useNow = false, dismiss = { login = false }) {
            login = false
            error = false
            raw = ""
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { login = true }) {
                Text(strings[if (updated == null) Label.BILI_LOGIN else Label.BILI_RELOGIN])
            }
            if (updated != null) TextButton(onClick = {
                raw = ""
                if (preset.useBiliCookie) workspace.preset(site, preset.copy(useBiliCookie = false))
                change { saved.delete() }
            }) { Text(strings[Label.BILI_LOGIN_REMOVE]) }
        }
        if (updated != null) {
            Text(strings[Label.BILI_LOGIN_READY], style = MaterialTheme.typography.bodyMedium)
            Text(strings[Label.BILI_COOKIE_NOTE], style = MaterialTheme.typography.bodySmall)
        }
        if (updated != null || preset.useBiliCookie) {
            Option(strings[Label.BILI_COOKIE_DEFAULT], preset.useBiliCookie) {
                workspace.preset(site, preset.copy(useBiliCookie = !preset.useBiliCookie))
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Option(strings[Label.ADVANCED] + " · Cookie", advanced) { advanced = !advanced; raw = "" }
        if (bili) TextButton(onClick = { guide = true }) { Text(strings[Label.BILI_GUIDE]) }
    }
    if (bili && guide) BiliCookieGuide(strings) { guide = false }
    if (advanced) {
        if (bili && updated == null) Text(strings[Label.BILI_COOKIE_NOTE])
        Text(updated?.let { strings[Label.COOKIE_DATE] + " · " + java.util.Date(it) } ?: strings[Label.NO_COOKIE])
        OutlinedTextField(raw, { if (it.length <= 16384) raw = it else error = true },
            visualTransformation = PasswordVisualTransformation(), singleLine = true,
            label = { Text(strings[if (bili) Label.BILI_COOKIE_HINT else Label.COOKIE_HINT]) })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Option(strings[Label.APPLY], enabled = raw.isNotBlank()) {
                val value = raw
                raw = ""
                change { saved.replace(value, false) }
            }
            Option(strings[Label.IMPORT_FILE]) {
                picker.launch(arrayOf("*/*"))
            }
            if (!bili) Option(strings[Label.COOKIE_REMOVE], enabled = updated != null) {
                raw = ""
                change { saved.delete() }
            }
        }
    }
    if (error) Text(strings[Label.COOKIE_ERROR])
}

@Composable
internal fun AlbumTile(workspace: Workspace, panel: Panel, entry: MediaItem, strings: Strings, modifier: Modifier) {
    val position = requireNotNull(entry.position)
    val video = entry.type.kind == MediaKind.VIDEO
    val caption = "$position · " + strings[when {
        !entry.available -> Label.MISSING_ITEM
        video -> Label.VIDEO_ITEM
        else -> Label.IMAGE_ITEM
    }]
    val options = panel.overrides[position] ?: panel.options
    var expanded by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    val preview by produceState<ImageBitmap?>(null, entry.preview) {
        val url = entry.preview ?: return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val data = workspace.queue.thumbnail(url)
                decodePoster(data, 900)?.asImageBitmap()
            }.getOrNull()
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        preview?.let { bitmap ->
            Image(bitmap, caption, Modifier.fillMaxWidth().height(134.dp).clickable { zoom = true })
            if (zoom) Dialog(onDismissRequest = { zoom = false }) {
                Image(bitmap, caption, Modifier.fillMaxSize().clickable { zoom = false })
            }
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(panel.selected[position] == entry.id, { workspace.toggleEntry(position, entry.id) },
                enabled = entry.available && !panel.submitting)
            Text(caption)
        }
        if (video && entry.available) {
            val chosen = runCatching { entry.select(options.copy(mediaId = entry.id, allowMixed = true)).first() }.getOrNull()
            Text(chosen?.display(entry.website, strings) ?: strings.error(FailureCode.SELECTION))
            if (entry.streams.none { it.watermark == Watermark.CLEAN }) Text(strings[Label.NO_CLEAN])
            Option(strings[Label.QUALITY], expanded, !panel.submitting) { expanded = !expanded }
            if (expanded) {
                Text(strings[Label.QUALITY])
                for (quality in Quality.entries) Option(strings[quality.label], options.quality == quality && options.streams.isEmpty()) {
                    workspace.albumOptions(position, options.withQuality(quality))
                }
                Text(strings[Label.STREAM])
                Option(strings[Label.AUTO], options.streams.isEmpty()) { workspace.albumOptions(position, options.copy(streams = emptyList())) }
                Text(strings[Label.PREVIEW])
                for (format in listOf(null) + outputs.filterNot { it == OutputFormat.GIF })
                    Option(format?.title ?: strings[Label.AUTO], options.format == format) {
                        workspace.albumOptions(position, options.withFormat(format))
                    }
                for (stream in entry.choices(options)) Option(stream.display(entry.website, strings), stream.id in options.streams) {
                    workspace.albumOptions(position, options.withStream(stream))
                }
            }
        }
    }
}
