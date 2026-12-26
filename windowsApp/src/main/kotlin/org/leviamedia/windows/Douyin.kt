// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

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
import androidx.compose.material.*
import javax.swing.JFileChooser
import androidx.compose.ui.graphics.toComposeImageBitmap

@Composable
private fun Option(label: String, selected: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
    Command(label, selected, enabled = enabled, onClick = click)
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
    if (updated == null && !active) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Option(strings[Label.ANONYMOUS], !active, !panel.submitting) {
            if (active) workspace.biliIdentity(false)
        }
        Option(strings[if (active) Label.USE_COOKIE else Label.BILI_COOKIE_BEST], active, updated != null && !panel.submitting) {
            if (!active || panel.problem != null) workspace.biliIdentity(true)
        }
    }
}

@Composable
private fun BiliCookieGuide(strings: Strings, close: () -> Unit) {
    val theme = LocalFluent.current
    Dialog(onDismissRequest = close) {
        Column(Modifier.width(520.dp).heightIn(max = 600.dp).background(theme.surface)
            .border(1.dp, theme.edge).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(strings[Label.BILI_GUIDE_TITLE], style = MaterialTheme.typography.h6, color = theme.ink)
            val scroll = rememberScrollState()
            Box(Modifier.weight(1f, fill = false)) {
                Column(Modifier.verticalScroll(scroll).padding(end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(strings[Label.BILI_GUIDE_PRIVACY], Modifier.background(theme.rail).padding(12.dp), color = theme.ink)
                    for ((heading, body) in strings.biliCookieGuide(android = false)) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(heading, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = theme.ink)
                            Text(body, color = theme.secondary)
                        }
                    }
                }
                VerticalScrollbar(rememberScrollbarAdapter(scroll),
                    Modifier.align(androidx.compose.ui.Alignment.CenterEnd).fillMaxHeight())
            }
            Command(strings[Label.BILI_GUIDE_CLOSE], true,
                Modifier.align(androidx.compose.ui.Alignment.End), onClick = close)
        }
    }
}

@Composable
internal fun CookieSettings(workspace: Workspace, strings: Strings, site: Website, preset: SitePreset) {
    val saved = workspace.queue.cookies(site) ?: return
    val bili = site == Website.BILIBILI
    val updated by saved.updated.collectAsState()
    val scope = rememberCoroutineScope()
    var advanced by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(false) }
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
    } else if (updated != null || preset.useBiliCookie) {
        Option(strings[Label.BILI_COOKIE_DEFAULT], preset.useBiliCookie) {
            workspace.preset(site, preset.copy(useBiliCookie = !preset.useBiliCookie))
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Option(strings[Label.ADVANCED] + " · Cookie", advanced) { advanced = !advanced; raw = "" }
        if (bili) Command(strings[Label.BILI_GUIDE], icon = "\uE897") { guide = true }
    }
    if (bili && guide) BiliCookieGuide(strings) { guide = false }
    if (advanced) {
        if (bili) Text(strings[Label.BILI_COOKIE_NOTE])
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
                val chooser = JFileChooser()
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION)
                    importFile { chooser.selectedFile.inputStream() }
            }
            Option(strings[Label.COOKIE_REMOVE], enabled = updated != null) {
                raw = ""
                if (bili && preset.useBiliCookie) workspace.preset(site, preset.copy(useBiliCookie = false))
                change { saved.delete() }
            }
        }
        if (error) Text(strings[Label.COOKIE_ERROR])
    }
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
                org.jetbrains.skia.Image.makeFromEncoded(data).toComposeImageBitmap()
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
