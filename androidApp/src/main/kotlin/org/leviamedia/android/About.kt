// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.leviamedia.core.*
import org.leviamedia.core.Strings
import org.leviamedia.local.*
import androidx.compose.material3.*
import androidx.compose.ui.res.painterResource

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
        Image(painterResource(R.drawable.levia_white), null, Modifier.size(72.dp))
        Text("Levia  $displayVersion", fontWeight = FontWeight.Bold)
        AboutLink(Releases.repo) { open(Releases.repo) }
        AboutLink("GPL-3.0-only") { open(Releases.repo + "/blob/main/LICENSE") }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(strings[Label.AUTO_APP], Modifier.weight(1f))
            Switch(state.autoApp, { updates.automatic(true, it) }, enabled = state.ready)
        }
        AboutLink(strings[Label.UPDATES], state.ready && result?.status != Label.LOOKING) {
            expanded = false
            updates.checkApp()
        }
        AboutLink(strings[Label.RELEASES]) { open(Releases.pages) }
        result?.let { update ->
            Text(strings[update.status] + (update.reset?.let { " · $it" } ?: ""))
            update.tag?.let { tag ->
                Text(strings[Label.LATEST] + " · $tag")
                AboutLink(strings[Label.RELEASE_PAGE]) { open(Releases.pages + "/tag/" + tag) }
            }
            update.asset?.let { url -> AboutLink(strings[Label.INSTALLER]) { open(url) } }
            val notes = update.notes
            (if (expanded) notes else notes.take(450)).lineSequence().forEach { line ->
                val header = line.startsWith("#")
                Text(line.trimStart('#', ' ').replaceFirst(Regex("^[-*] "), "• "),
                    fontWeight = if (header) FontWeight.Bold else FontWeight.Normal)
            }
            if (!expanded && notes.length > 450) AboutLink(strings[Label.FULL_NOTES]) { expanded = true }
        }
        Text("yt-dlp  " + (state.engineVersion ?: "…"), fontWeight = FontWeight.Bold)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(strings[Label.AUTO_ENGINE], Modifier.weight(1f))
            Switch(state.autoEngine, { updates.automatic(false, it) }, enabled = state.ready)
        }
        val idle = state.ready && state.engineStatus != Label.LOOKING
        AboutLink(strings[Label.ENGINE_CHECK], idle) { updates.checkEngine() }
        state.engineStatus?.let { Text(strings[it]) }
        if (state.external) AboutLink(strings[Label.ENGINE_RESET], idle) { updates.checkEngine(reset = true) }
        Text(strings[Label.ENGINE_BUNDLED])
        if (state.saveFailed) Text(strings[Label.UPDATE_SAVE_FAILED])
        AboutLink(strings[Label.BACK]) { workspace.navigate(Label.SETTINGS) }
    }
}

@Composable
private fun AboutLink(title: String, enabled: Boolean = true, click: () -> Unit) {
    TextButton(click, enabled = enabled) { Text(title) }
}
