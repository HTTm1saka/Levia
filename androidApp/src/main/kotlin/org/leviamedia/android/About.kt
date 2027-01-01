// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.leviamedia.core.*
import org.leviamedia.core.Strings
import org.leviamedia.local.*
import androidx.compose.material3.*

private val displayVersion = BuildConfig.VERSION_NAME

@Composable
fun About(workspace: Workspace, strings: Strings) {
    val handler = LocalUriHandler.current
    val updates = workspace.queue.updates
    val state by updates.state.collectAsState()
    val result = state.release
    var expanded by remember { mutableStateOf(false) }
    fun open(url: String) {
        runCatching { handler.openUri(url) }.onFailure { workspace.problem(FailureCode.UNAVAILABLE) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Levia  $displayVersion", fontWeight = FontWeight.Bold)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(strings[Label.AUTO_APP], Modifier.weight(1f))
            Switch(state.autoApp, { updates.automatic(true, it) }, enabled = state.ready)
        }
        AboutLink(strings[Label.UPDATES], state.ready && result?.status != Label.LOOKING) {
            expanded = false
            updates.checkApp()
        }
        result?.let { update ->
            UpdateMessage(strings, update.status, update.reset)
            update.tag?.let { tag ->
                Text(strings[if (update.status == Label.NEW_VERSION || update.status == Label.CURRENT)
                    Label.LATEST else Label.CACHED_RELEASE] + " · $tag")
                AboutLink(strings[Label.RELEASE_PAGE]) { open(Releases.pages + "/tag/" + tag) }
            }
            update.asset?.let { url -> AboutLink(strings[Label.INSTALLER]) { open(url) } }
        }
        if (result?.status in listOf(Label.RATE_LIMIT, Label.API_ERROR, Label.UPDATE_NETWORK)) {
            AboutLink(strings[Label.BROWSER_LATEST]) { open(Releases.pages + "/latest") }
        } else AboutLink(strings[Label.RELEASES]) { open(Releases.pages) }
        HorizontalDivider()
        Text("yt-dlp  " + (state.engineVersion ?: if (state.ready) "—" else "…"), fontWeight = FontWeight.Bold)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(strings[Label.AUTO_ENGINE], Modifier.weight(1f))
            Switch(state.autoEngine, { updates.automatic(false, it) }, enabled = state.ready)
        }
        val idle = state.ready && state.engineStatus != Label.LOOKING
        AboutLink(strings[Label.ENGINE_CHECK], idle) { updates.checkEngine() }
        state.engineStatus?.let { UpdateMessage(strings, it, state.engineReset) }
        if (state.external) AboutLink(strings[Label.ENGINE_RESET], idle) { updates.checkEngine(reset = true) }
        Text(strings[Label.ENGINE_BUNDLED])
        if (state.saveFailed) Text(strings[Label.UPDATE_SAVE_FAILED])
        result?.notes?.takeIf { it.isNotBlank() }?.let { notes ->
            HorizontalDivider()
            (if (expanded) notes else notes.take(450)).lineSequence().forEach { line ->
                val header = line.startsWith("#")
                Text(line.trimStart('#', ' ').replaceFirst(Regex("^[-*] "), "• "),
                    fontWeight = if (header) FontWeight.Bold else FontWeight.Normal)
            }
            if (!expanded && notes.length > 450) AboutLink(strings[Label.FULL_NOTES]) { expanded = true }
        }
        HorizontalDivider()
        AboutLink(Releases.repo) { open(Releases.repo) }
        AboutLink("GPL-3.0-only") { open(Releases.repo + "/blob/main/LICENSE") }
        AboutLink(strings[Label.BACK]) { workspace.navigate(Label.HOME) }
    }
}

@Composable
private fun UpdateMessage(strings: Strings, status: Label, reset: Instant?) {
    val time = reset?.let {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault()).format(it)
    }
    Text(strings[status] + if (time == null) "" else " · " + strings[Label.RETRY_AT] + " " + time)
}

@Composable
private fun AboutLink(title: String, enabled: Boolean = true, click: () -> Unit) {
    TextButton(click, enabled = enabled) { Text(title) }
}
