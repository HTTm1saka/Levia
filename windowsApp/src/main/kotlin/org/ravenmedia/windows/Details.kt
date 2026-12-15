// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import org.ravenmedia.core.*
import org.ravenmedia.local.*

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
        if (panel.loading) {
            item { Text(strings.stage(Stage.RESOLVING)) }
        } else if (media != null) {
            item { Text(media.title ?: media.id, fontSize = 18.sp) }
            if (media.entries.isNotEmpty()) {
                item { Text(strings[Label.GROUP]) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Command(strings[Label.SELECT_PAGE]) { workspace.selectPage() }
                        if (panel.selected.isNotEmpty()) {
                            Command("${strings[Label.SELECTED]} (${panel.selected.size})", true) { workspace.submit() }
                        }
                        if (panel.offset > 0) Command(strings[Label.PREVIOUS]) { workspace.configure(offset = panel.offset - 50) }
                        if (media.entries.size > 50) Command(strings[Label.NEXT]) { workspace.configure(offset = panel.offset + 50) }
                    }
                }
                itemsIndexed(media.entries.take(50)) { index, item ->
                    val position = item.position ?: panel.offset + index + 1
                    Row {
                        Command(position.toString(), position in panel.selected) { workspace.toggleEntry(position, item.id) }
                        Command(item.title ?: item.id, modifier = Modifier.weight(1f)) { workspace.configure(position) }
                    }
                }
            } else {
                if (media.type.kind == MediaKind.UNKNOWN) item { Text(strings[Label.UNKNOWN]) }
                item { FormatSettings(panel, workspace, strings, false) }
                if (options.output(media) == OutputFormat.GIF) item { GifSettings(options, workspace, strings) }
                item { Command(strings[Label.ADD], true) { workspace.submit() } }
                item { Text(strings[Label.STREAM], fontSize = 18.sp) }
                item { Command(strings[Label.AUTO], options.streams.isEmpty()) { workspace.options(options.copy(streams = emptyList())) } }
                items(media.streams.reversed()) { stream ->
                    Command(stream.description(), stream.id in options.streams) {
                        workspace.options(options.copy(streams = listOf(stream.id)))
                    }
                }
            }
        }
    }
}

@Composable
fun FormatSettings(panel: Panel, workspace: Workspace, strings: Strings, local: Boolean) {
    val options = panel.options
    val selected = options.format ?: if (local) OutputFormat.GIF else null
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(strings[Label.PREVIEW])
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!local) Command(strings[Label.AUTO], selected == null) { workspace.options(options.copy(format = null)) }
            for (format in OutputFormat.entries) {
                if (local && format == OutputFormat.SOURCE) continue
                Command(if (format == OutputFormat.SOURCE) strings[Label.SOURCE] else format.name, selected == format) {
                    workspace.options(options.copy(format = format))
                }
            }
        }
        if (selected in setOf(OutputFormat.MP4, OutputFormat.MKV)) {
            Text(strings[Label.ENCODER])
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (encoder in listOf(AvcEncoder.AUTO) + panel.encoders) {
                    Command(encoder.name, options.encoder == encoder) { workspace.options(options.copy(encoder = encoder)) }
                }
            }
        }
    }
}

@Composable
fun GifSettings(options: DownloadOptions, workspace: Workspace, strings: Strings) {
    val gif = options.gif
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(strings[Label.LOOPS], listOf(0, 1, 2, 3, 5), gif.loops, strings) {
            workspace.options(options.copy(gif = gif.copy(loops = requireNotNull(it))))
        }
        if (workspace.panel.value.selection != null) {
            Command(strings[Label.KEEP], gif.keepSource) { workspace.options(options.copy(gif = gif.copy(keepSource = !gif.keepSource))) }
        }
        Choice(strings[Label.SIZE], listOf(null, 320, 480, 720, 1080), gif.width, strings) {
            workspace.options(options.copy(gif = gif.copy(width = it)))
        }
        Choice(strings[Label.FPS], listOf(null, 10, 15, 24, 30), gif.fps, strings) {
            workspace.options(options.copy(gif = gif.copy(fps = it)))
        }
        Choice(strings[Label.COLORS], listOf(32, 64, 128, 256), gif.colors, strings) {
            workspace.options(options.copy(gif = gif.copy(colors = requireNotNull(it))))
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
