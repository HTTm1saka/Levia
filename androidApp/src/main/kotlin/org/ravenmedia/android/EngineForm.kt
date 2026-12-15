// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.ravenmedia.core.Label
import org.ravenmedia.core.Strings
import org.ravenmedia.local.Workspace

@Composable
fun EngineForm(workspace: Workspace, strings: Strings) {
    val saved by workspace.settings.collectAsState()
    var input by remember(saved) { mutableStateOf(saved.preview()) }
    var rejected by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(strings[Label.ADVANCED])
        Text("yt-dlp   --limit-rate (B/s)   --socket-timeout (s)   --concurrent-fragments")
        Text("FFmpeg   -threads")
        Text("FFprobe   -probesize (B)   -analyzeduration (µs)")
        OutlinedTextField(input, {
            if (it.length <= 512) input = it
            rejected = false
        }, Modifier.fillMaxWidth(), isError = rejected)
        if (rejected) Text(strings[Label.OPTIONS_ERROR])
        if (saved.values.isNotEmpty()) Text(saved.preview())
        Button(onClick = { rejected = !workspace.applyOptions(input) }) { Text(strings[Label.APPLY]) }
    }
}
