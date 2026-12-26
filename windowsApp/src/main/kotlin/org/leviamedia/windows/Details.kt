// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import org.leviamedia.core.*
import org.leviamedia.local.*

@Composable
fun Details(workspace: Workspace, panel: Panel, strings: Strings) {
    val theme = LocalFluent.current
    val options = panel.options
    val media = panel.item
    LazyColumn(Modifier.fillMaxHeight().width(460.dp).background(theme.surface).border(1.dp, theme.edge),
        contentPadding = PaddingValues(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Command(strings[Label.CANCEL]) { workspace.navigate(Label.HOME) } }
        item { Text(strings[Label.DETAILS], fontSize = 24.sp) }
        if (panel.problem != null) item { Text(strings.error(requireNotNull(panel.problem))) }
        if (panel.problem != null && panel.item == null && panel.selection?.website == Website.DOUYIN)
            item { ParserActions(workspace, panel, strings) }
        if (panel.selection?.website == Website.BILIBILI)
            item { BiliIdentity(workspace, panel, strings) }
        if (panel.loading) {
            item { Text(strings.stage(Stage.RESOLVING)) }
        } else if (media != null) {
            item { Text(media.title ?: media.id, fontSize = 18.sp) }
            if (media.album || media.entries.isNotEmpty()) {
                item { Text(strings[Label.GROUP]) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Command(strings[panel.selectionLabel], enabled = panel.canToggle) { workspace.selectPage() }
                        if (panel.selected.isNotEmpty()) {
                            Command("${strings[Label.SELECTED]} (${panel.selected.size})", true) { workspace.submit() }
                        }
                        if (panel.offset > 0) Command(strings[Label.PREVIOUS]) { workspace.configure(offset = panel.offset - 50) }
                        if (!media.album && media.entries.size > 50) Command(strings[Label.NEXT]) { workspace.configure(offset = panel.offset + 50) }
                    }
                }
                if (media.album) {
                    items(panel.visibleEntries.chunked(2)) { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { entry ->
                                key(entry.id, entry.position) {
                                    AlbumTile(workspace, panel, entry, strings, Modifier.weight(1f))
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else itemsIndexed(panel.visibleEntries) { index, item ->
                    val position = item.position ?: panel.offset + index + 1
                    Row {
                        Command(position.toString(), panel.selected[position] == item.id, enabled = item.available && !panel.submitting) { workspace.toggleEntry(position, item.id) }
                        Command(item.title ?: item.id, modifier = Modifier.weight(1f)) { workspace.configure(position) }
                    }
                }
            } else {
                strings.douyinMerge(media, options)?.let { note -> item { Text(note) } }
                if (media.website == Website.DOUYIN && media.streams.none { it.watermark == Watermark.CLEAN })
                    item { Text(strings[Label.NO_CLEAN]) }
                if (media.type.kind == MediaKind.UNKNOWN) item { Text(strings[Label.UNKNOWN]) }
                item { FormatSettings(panel, workspace, strings) }
                if (options.output(media) == OutputFormat.GIF) item { GifSettings(options, workspace, strings) }
                item {
                    val format = options.previewFormat(media)
                    val title = if (format == OutputFormat.SOURCE) strings[Label.AUTO] else format.title
                    Command(strings[Label.ADD] + " · " + title, true) { workspace.submit() }
                }
                item { Text(strings[if (media.subtitles.isEmpty()) Label.NO_SUBS else Label.SUBTITLES]) }
                if (media.subtitles.isNotEmpty()) item {
                    Command(strings[Label.OFF], options.subtitle == null) { workspace.options(options.copy(subtitle = null)) }
                }
                items(media.subtitles) { track ->
                    Command(track.description(strings), options.subtitle == track) { workspace.options(options.copy(subtitle = track)) }
                }
                item { Text(strings[Label.STREAM], fontSize = 18.sp) }
                item { Command(strings[Label.AUTO], options.streams.isEmpty()) { workspace.options(options.copy(streams = emptyList())) } }
                items(media.choices(options)) { stream ->
                    Command(stream.display(media.website, strings), stream.id in options.streams) {
                        workspace.options(options.withStream(stream))
                    }
                }
            }
        }
    }
}

@Composable
fun FormatSettings(panel: Panel, workspace: Workspace, strings: Strings) {
    val options = panel.options
    val selected = options.format
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(strings[Label.PREVIEW])
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Command(strings[Label.AUTO], selected == null) { workspace.options(options.withFormat(null)) }
            for (format in outputs.filterNot { panel.selection?.website == Website.DOUYIN && it == OutputFormat.GIF }) {
                Command(format.title, selected == format) {
                    workspace.options(options.withFormat(format))
                }
            }
        }
        Text(strings[Label.QUALITY])
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (quality in Quality.entries) Command(strings[quality.label], options.quality == quality) {
                workspace.options(options.withQuality(quality))
            }
        }
    }
}

@Composable
fun GifSettings(options: DownloadOptions, workspace: Workspace, strings: Strings) {
    val gif = options.gif
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (workspace.panel.value.selection != null) {
            Command(strings[Label.KEEP], gif.keepSource) { workspace.options(options.copy(gif = gif.copy(keepSource = !gif.keepSource))) }
        }
        Choice(strings[Label.SIZE], listOf(null, 320, 480, 720, 1080), gif.width, strings) {
            workspace.options(options.copy(gif = gif.copy(width = it)))
        }
        Choice(strings[Label.FPS], listOf(null, 10, 15, 24, 30), gif.fps, strings) {
            workspace.options(options.copy(gif = gif.copy(fps = it)))
        }
    }
}

@Composable
private fun Choice(title: String, values: List<Int?>, value: Int?, strings: Strings, change: (Int?) -> Unit) {
    Text(title)
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        values.forEach { option -> Command(option?.toString() ?: strings[Label.AUTO], value == option) { change(option) } }
    }
}
