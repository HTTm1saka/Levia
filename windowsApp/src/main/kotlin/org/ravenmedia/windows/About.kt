// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.ravenmedia.core.*
import org.ravenmedia.core.Strings
import org.ravenmedia.local.*
import androidx.compose.material.*
import androidx.compose.ui.graphics.toComposeImageBitmap

internal val displayVersion = System.getProperty("levia.version", "?")

@Composable
fun About(workspace: Workspace, strings: Strings) {
    val handler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<ReleaseResult?>(null) }
    var expanded by remember { mutableStateOf(false) }
    fun open(url: String) {
        runCatching { handler.openUri(url) }.onFailure { workspace.problem(FailureCode.UNAVAILABLE) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val icon = remember { javax.imageio.ImageIO.read(WindowsTasks::class.java.getResource("/raven.png")).toComposeImageBitmap() }
        Image(icon, null, Modifier.size(72.dp))
        Text("Levia  $displayVersion", fontWeight = FontWeight.Bold)
        AboutLink(Releases.repo) { open(Releases.repo) }
        AboutLink("GPL-3.0-only") { open(Releases.repo + "/blob/main/LICENSE") }
        AboutLink(strings[Label.UPDATES], result?.status != Label.LOOKING) {
            result = ReleaseResult(Label.LOOKING)
            expanded = false
            scope.launch { result = Releases.check(displayVersion, false) }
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
        AboutLink(strings[Label.BACK]) { workspace.navigate(Label.SETTINGS) }
    }
}

@Composable
private fun AboutLink(title: String, enabled: Boolean = true, click: () -> Unit) {
    Command(title, enabled = enabled, onClick = click)
}
