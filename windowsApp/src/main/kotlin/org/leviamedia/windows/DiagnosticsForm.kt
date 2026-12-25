// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.leviamedia.core.Client
import org.leviamedia.core.Diagnostics
import org.leviamedia.core.FailureCode
import org.leviamedia.core.Label
import org.leviamedia.core.Strings
import org.leviamedia.local.Workspace

@Composable
fun DiagnosticsForm(workspace: Workspace, strings: Strings) {
    val scope = rememberCoroutineScope()
    var errorsOnly by remember { mutableStateOf(true) }
    var report by remember { mutableStateOf<String?>(null) }
    Text(strings[Label.PRIVACY])
    val tracing by workspace.queue.detailedLog.collectAsState()
    Command(strings[Label.LOG_TRACE], tracing) { workspace.queue.detailedLog.value = !tracing }
    Text(strings[Label.LOG_TRACE_INFO])
    Text(strings[Label.LOG_POLICY])
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Command(strings[Label.ERRORS], errorsOnly) { errorsOnly = true; report = null }
        Command(strings[Label.ALL_EVENTS], !errorsOnly) { errorsOnly = false; report = null }
    }
    Command(strings[Label.REPORT], false) { report = Diagnostics.preview(workspace.queue.states.value, Client.WINDOWS, errorsOnly, System.currentTimeMillis(), version = displayVersion, lookups = workspace.queue.lookupFailures) }
    report?.let { preview ->
        Text(preview.ifEmpty { strings[Label.NO_EVENTS] })
        if (preview.isNotEmpty()) {
            Command(strings[Label.COPY], false) { runCatching { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(preview), null) }.onFailure { workspace.problem(FailureCode.STORAGE) } }
        }
    }
    Command(strings[Label.CLEAR_LOGS], false) { scope.launch {
        try {
            workspace.queue.clearEvents()
            report = null
        } catch (_: Exception) {
            workspace.problem(FailureCode.STORAGE)
        }
    } }
}
