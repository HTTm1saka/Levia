// SPDX-License-Identifier: GPL-3.0-only
package org.ravenmedia.android

import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.ravenmedia.core.*
import org.ravenmedia.core.Strings
import org.ravenmedia.local.Workspace

internal suspend fun saveReport(resolver: ContentResolver, uri: Uri, snapshot: String) = withContext(Dispatchers.IO) {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT && snapshot.isNotBlank())
    val bytes = snapshot.encodeToByteArray()
    val stream = resolver.openOutputStream(uri, "wt") ?: throw RavenException(FailureCode.STORAGE)
    stream.use { it.write(bytes) }
    val source = resolver.openInputStream(uri) ?: throw RavenException(FailureCode.STORAGE)
    source.buffered().use { input ->
        for (byte in bytes) check(input.read() == (byte.toInt() and 255))
        check(input.read() == -1)
    }
}

internal class LogText(val plain: String, val detailed: String)

internal fun appBuildId() = "${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"

internal fun androidLogVersion() = "${BuildConfig.VERSION_NAME} versionCode=${BuildConfig.VERSION_CODE} " +
    "variant=${BuildConfig.BUILD_TYPE} abi=${if (android.os.Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS.firstOrNull() else Build.SUPPORTED_32_BIT_ABIS.firstOrNull()}"

internal fun taskReport(tasks: List<TaskState>, errorsOnly: Boolean, lookups: List<LookupFailure> = emptyList()): LogText {
    val now = System.currentTimeMillis()
    fun render(addresses: Boolean) = Diagnostics.preview(tasks, Client.ANDROID, errorsOnly, now,
        Build.VERSION.SDK_INT, addresses, androidLogVersion(), lookups)
    return LogText(render(false), render(true))
}

// Keep the picker registered outside the scrolling list, including while an activity is recreated.
@Composable
internal fun rememberLogPreview(strings: Strings): (LogText) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by rememberSaveable { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<Label?>(null) }
    var addressed by rememberSaveable { mutableStateOf<String?>(null) }
    var addresses by rememberSaveable { mutableStateOf(false) }
    var includeIp by rememberSaveable { mutableStateOf(false) }
    var network by rememberSaveable { mutableStateOf<String?>(null) }
    var ipFailed by remember { mutableStateOf(false) }
    val saving = message == Label.LOG_SAVING
    val preview = (if (addresses) addressed else report)?.let { base -> network?.let { "$it\n\n$base" } ?: base }
    val ready = !saving && (!includeIp || network != null)
    LaunchedEffect(includeIp, report) {
        if (includeIp && report != null && network == null) {
            network = withContext(Dispatchers.IO) { runCatching { NetworkSnapshot.capture(context) }.getOrNull() }
            ipFailed = network == null
        }
    }
    fun closePreview() {
        report = null
        addressed = null
        addresses = false
        network = null
        includeIp = false
        ipFailed = false
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val snapshot = preview
        if (uri == null || snapshot == null) {
            message = null
        } else {
            message = Label.LOG_SAVING
            scope.launch {
                message = try {
                    saveReport(context.contentResolver, uri, snapshot)
                    Label.LOG_SAVED
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    Label.LOG_SAVE_FAILED
                }
            }
        }
    }
    preview?.let { text ->
        AlertDialog(
            onDismissRequest = { if (!saving) closePreview() },
            title = { Text(strings[Label.LOG_PREVIEW]) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings[Label.LOG_NOTICE])
                    if (addressed != null) {
                        Row(Modifier.fillMaxWidth().toggleable(addresses, enabled = !saving, role = Role.Checkbox) {
                            addresses = it
                            message = null
                        }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = addresses, onCheckedChange = null, enabled = !saving)
                            Spacer(Modifier.width(8.dp))
                            Text(strings[Label.LOG_ADDRESSES])
                        }
                    }
                    if (text.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().toggleable(includeIp, enabled = !saving, role = Role.Checkbox) {
                                network = null
                                message = null
                                ipFailed = false
                                includeIp = it
                            }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = includeIp, onCheckedChange = null, enabled = !saving)
                            Spacer(Modifier.width(8.dp))
                            Text(strings[Label.LOG_LOCAL_IP])
                            if (includeIp && network == null && !ipFailed) CircularProgressIndicator(Modifier.size(18.dp))
                        }
                    }
                    if (ipFailed) Text(strings[Label.LOG_IP_FAILED], color = MaterialTheme.colorScheme.error)
                    Text(text.ifEmpty { strings[Label.NO_EVENTS] },
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    message?.let { Text(strings[it], color = if (it == Label.LOG_SAVE_FAILED)
                        MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
                }
            },
            confirmButton = {
                if (text.isNotEmpty()) Button(enabled = ready, onClick = {
                    message = null
                    runCatching { picker.launch("Levia-log-${appBuildId()}-${System.currentTimeMillis()}.txt") }
                        .onFailure { message = Label.LOG_SAVE_FAILED }
                }) { Text(strings[Label.SAVE_LOG]) }
            },
            dismissButton = {
                FlowRow {
                    TextButton(enabled = !saving, onClick = { closePreview() }) { Text(strings[Label.CLOSE_LOG]) }
                    if (text.isNotEmpty()) TextButton(enabled = ready, onClick = {
                        message = runCatching {
                            context.getSystemService(android.content.ClipboardManager::class.java)
                                .setPrimaryClip(android.content.ClipData.newPlainText("Levia", text))
                            Label.LOG_COPIED
                        }.getOrDefault(Label.ERROR)
                    }) { Text(strings[Label.COPY]) }
                }
            },
        )
    }
    return { value ->
        closePreview()
        message = null
        addressed = value.detailed.takeIf { it != value.plain }
        report = value.plain
    }
}

@Composable
internal fun DiagnosticsForm(workspace: Workspace, strings: Strings, preview: (LogText) -> Unit) {
    val scope = rememberCoroutineScope()
    var errorsOnly by rememberSaveable { mutableStateOf(true) }
    Text(strings[Label.PRIVACY])
    val tracing by workspace.queue.detailedLog.collectAsState()
    Row(Modifier.fillMaxWidth().toggleable(tracing, role = Role.Switch) {
        workspace.queue.detailedLog.value = it
    }, verticalAlignment = Alignment.CenterVertically) {
        Text(strings[Label.LOG_TRACE], Modifier.weight(1f))
        Switch(tracing, onCheckedChange = null)
    }
    Text(strings[Label.LOG_TRACE_INFO], style = MaterialTheme.typography.bodySmall)
    Text(strings[Label.LOG_POLICY])
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(errorsOnly, { errorsOnly = true }, label = { Text(strings[Label.ERRORS]) })
        FilterChip(!errorsOnly, { errorsOnly = false }, label = { Text(strings[Label.ALL_EVENTS]) })
    }
    TextButton(onClick = { preview(taskReport(workspace.queue.states.value, errorsOnly, workspace.queue.lookupFailures)) }) {
        Text(strings[Label.EXPORT_LOG] + " · " + strings[Label.REPORT])
    }
    TextButton(onClick = { scope.launch {
        try {
            workspace.queue.clearEvents()
        } catch (_: Exception) {
            workspace.problem(FailureCode.STORAGE)
        }
    } }) { Text(strings[Label.CLEAR_LOGS]) }
}
