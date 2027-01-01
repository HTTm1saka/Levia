// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.leviamedia.core.Label
import org.leviamedia.core.Strings
import org.leviamedia.local.Workspace

@Composable
fun EngineForm(workspace: Workspace, strings: Strings) {
    val saved by workspace.settings.collectAsState()
    var input by remember(saved) { mutableStateOf(saved.preview()) }
    var rejected by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        org.leviamedia.ui.GifDefaults(workspace, strings)
        val audio by workspace.audio.collectAsState()
        Text(strings[Label.AUDIO_SETTINGS])
        Text(strings[Label.AUDIO_NOTE])
        AudioRow("M4A · kbps", audio.aac, listOf(64, 96, 128, 160, 192, 224, 256, 320)) {
            workspace.setAudio(audio.copy(aac = it))
        }
        AudioRow("MP3 · kbps", audio.mp3, org.leviamedia.core.AudioSettings.mp3Rates) {
            workspace.setAudio(audio.copy(mp3 = it))
        }
        AudioRow("Opus · kbps", audio.opus, listOf(32, 48, 64, 96, 128, 160, 192, 224, 256, 320)) {
            workspace.setAudio(audio.copy(opus = it))
        }
        AudioRow("FLAC", audio.flac, (0..12).toList()) { workspace.setAudio(audio.copy(flac = it)) }
        Text(strings[Label.ADVANCED])
        Text("yt-dlp   --limit-rate (B/s)   --socket-timeout (s)   --concurrent-fragments")
        OutlinedTextField(input, {
            if (it.length <= 512) input = it
            rejected = false
        }, Modifier.fillMaxWidth(), isError = rejected)
        if (rejected) Text(strings[Label.OPTIONS_ERROR])
        if (saved.values.isNotEmpty()) Text(saved.preview())
        Button(onClick = { rejected = !workspace.applyOptions(input) }) { Text(strings[Label.APPLY]) }
    }
}

@Composable
private fun AudioRow(title: String, current: Int, values: List<Int>, change: (Int) -> Unit) {
    Text(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (value in values) FilterChip(value == current, { change(value) }, label = { Text(value.toString()) })
    }
}
