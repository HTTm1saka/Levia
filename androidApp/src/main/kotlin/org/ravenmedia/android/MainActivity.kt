// SPDX-License-Identifier: GPL-3.0-only

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class)

package org.ravenmedia.android

import android.app.Application
import android.content.*
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.*
import org.ravenmedia.core.*
import org.ravenmedia.core.Strings
import org.ravenmedia.local.*

class RavenApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val queue by lazy { scope.async { createQueue(this@RavenApplication) } }
}

class MainActivity : ComponentActivity() {
    private fun sharedText(): String? = runCatching {
        if (intent.type != "text/plain") return null
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            Intent.ACTION_SEND_MULTIPLE -> intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)
                ?.takeIf { it.size <= 100 }?.joinToString("\n")
            else -> null
        }
        text?.takeIf { it.length <= WebLinks.maxInput && WebLinks.parse(it).isNotEmpty() }
    }.getOrNull()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val incoming = sharedText()
        val preferences = getSharedPreferences("appearance", MODE_PRIVATE)
        setContent {
            var dynamic by remember { mutableStateOf(preferences.getBoolean("dynamic", true)) }
            var mode by remember { mutableStateOf(preferences.getString("mode", Label.SYSTEM.name)) }
            var language by remember { mutableStateOf(preferences.getString("language", Locale.getDefault().language)) }
            val strings = remember(language) { Strings(language == "zh") }
            val dark = when (mode) {
                Label.DARK.name -> true
                Label.LIGHT.name -> false
                else -> isSystemInDarkTheme()
            }
            val colors = when {
                dynamic && dark -> dynamicDarkColorScheme(this)
                dynamic -> dynamicLightColorScheme(this)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            SideEffect {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
            MaterialExpressiveTheme(colorScheme = colors) {
                val scope = rememberCoroutineScope()
                var workspace by remember { mutableStateOf<Workspace?>(null) }
                var failed by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    try {
                        val queue = (application as RavenApplication).queue.await()
                        workspace = Workspace(scope, queue, preferences.getString("arguments", "").orEmpty(),
                            preferences.getString("presets", "{}") ?: "{}",
                            preconnect = true, savePresets = { preferences.edit().putString("presets", it).apply() }) { value ->
                            preferences.edit().putString("arguments", value).apply()
                        }.also { if (incoming != null && savedInstanceState == null) it.receive(incoming) }
                    } catch (_: Exception) {
                        failed = true
                    }
                }
                val current = workspace
                if (current == null) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(contentAlignment = Alignment.Center) {
                            if (failed) Text(strings.error(FailureCode.COMPONENT_UNAVAILABLE)) else LoadingIndicator()
                        }
                    }
                } else {
                    val showLog = rememberLogPreview(strings)
                    RavenApp(current, strings, incoming != null, ::finish, showLog) {
                        Text(strings[Label.APPEARANCE], style = MaterialTheme.typography.titleLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(strings[Label.DYNAMIC], Modifier.weight(1f))
                            Switch(dynamic, onCheckedChange = {
                                dynamic = it
                                preferences.edit().putBoolean("dynamic", it).apply()
                            })
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(Label.SYSTEM, Label.LIGHT, Label.DARK).forEach { option ->
                                FilterChip(mode == option.name, onClick = {
                                    mode = option.name
                                    preferences.edit().putString("mode", option.name).apply()
                                }, label = { Text(strings[option]) })
                            }
                        }
                        Text(strings[Label.LANGUAGE])
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("zh" to "简体中文", "en" to "English").forEach { (key, title) ->
                                FilterChip(language == key, onClick = {
                                    language = key
                                    preferences.edit().putString("language", key).apply()
                                }, label = { Text(title) })
                            }
                        }
                        SiteForm(current, strings)
                        EngineForm(current, strings)
                        DiagnosticsForm(current, strings, showLog)
                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                            val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                            TextButton(onClick = { permission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text(strings[Label.NOTIFY])
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RavenApp(workspace: Workspace, strings: Strings, shared: Boolean, close: () -> Unit,
    showLog: (LogText) -> Unit, settings: @Composable ColumnScope.() -> Unit) {
    val panel by workspace.panel.collectAsState()
    val tasks by workspace.queue.states.collectAsState()
    DisposableEffect(workspace) { onDispose { workspace.cancelPreview() } }
    val context = LocalContext.current
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                workspace.submit(uri.toString())
            }.onFailure { workspace.problem(FailureCode.STORAGE) }
        }
    }
    val navigation = listOf(Label.HOME, Label.TASKS, Label.HISTORY, Label.CONVERT)
    BackHandler(panel.page != Label.HOME) { workspace.navigate(Label.HOME) }
    LaunchedEffect(tasks.any { it.stage !in setOf(Stage.PAUSED, Stage.CANCELED, Stage.COMPLETED, Stage.FAILED) }) {
        if (tasks.any { it.stage !in setOf(Stage.PAUSED, Stage.CANCELED, Stage.COMPLETED, Stage.FAILED) }) {
            runCatching { context.startForegroundService(Intent(context, TransferService::class.java)) }
                .onFailure { workspace.problem(FailureCode.INTERRUPTED) }
        }
    }
    Scaffold(bottomBar = {
        NavigationBar {
            navigation.forEach { page ->
                NavigationBarItem(panel.page == page, onClick = { workspace.navigate(page) },
                    icon = { NavigationSymbol(page) }, label = { Text(strings[page]) })
            }
        }
    }) { inset ->
        AnimatedContent(panel.page, Modifier.padding(inset)) { page ->
            val visible = tasks.forPage(page)
            if (page == Label.HOME) {
                DownloadHome(workspace, panel, strings, visible, shared, close, showLog) { state ->
                    TaskRow(workspace, state, strings, showLog)
                }
                return@AnimatedContent
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(strings[page], Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
                        if (page != Label.SETTINGS) TextButton(onClick = { workspace.navigate(Label.SETTINGS) }) {
                            Text(strings[Label.SETTINGS])
                        }
                    }
                }
                panel.problem?.let { problem -> item { Text(strings.error(problem), color = MaterialTheme.colorScheme.error) } }
                when (page) {
                    Label.CONVERT -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(strings[Label.LOCAL])
                            Formats(workspace, panel, strings, true)
                            if ((panel.options.format ?: OutputFormat.GIF) == OutputFormat.GIF) {
                                GifOptionsForm(workspace, panel.options, strings)
                            }
                            Button(onClick = { choose.launch(arrayOf("video/*", "audio/*")) }) { Text(strings[Label.CHOOSE]) }
                        }
                    }
                    Label.SETTINGS -> item { Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = settings) }
                    else -> Unit
                }
                if (page in listOf(Label.TASKS, Label.HISTORY) && visible.isEmpty()) {
                    item { Text(strings[Label.EMPTY]) }
                }
                items(visible, key = { it.spec.id }) { state ->
                    TaskRow(workspace, state, strings, showLog, Modifier.animateItem())
                }
            }
        }
    }
    if (panel.configuring) {
        ModalBottomSheet(onDismissRequest = workspace::closeDownload,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Configuration(workspace, panel, strings)
        }
    }
}

@Composable
private fun TaskRow(workspace: Workspace, state: TaskState, strings: Strings, showLog: (LogText) -> Unit,
                    modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val checks by workspace.fileChecks.collectAsState()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RecordCover(workspace, state, strings)
            Text(state.label(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        checks[state.spec.id]?.let { Text(strings[it]) }
        if (state.softwareFallback) Text(strings[Label.FALLBACK])
        Text(state.failure?.let { strings.error(it) } ?: strings.stage(state.stage) + state.metrics())
        val progress = state.progress?.fraction
        if (progress != null) {
            LinearWavyProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
        } else if (state.stage in setOf(Stage.DOWNLOADING, Stage.CONVERTING, Stage.MERGING, Stage.RESOLVING)) {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        }
        FlowRow {
            if (state.stage == Stage.FAILED || state.requests.isNotEmpty()) {
                TextButton(onClick = { showLog(taskReport(listOf(state), false)) }) {
                    Text(strings[Label.EXPORT_LOG])
                }
            }
            val tracing by workspace.queue.detailedLog.collectAsState()
            if (state.stage == Stage.FAILED && !tracing && state.spec.source.website != Website.LOCAL) {
                TextButton(onClick = { workspace.perform(state, Label.LOG_TRACE_RETRY) }) {
                    Text(strings[Label.LOG_TRACE_RETRY])
                }
            }
            val actions = if (state.stage == Stage.COMPLETED) state.actions() + Label.SHARE else state.actions()
            actions.forEach { action ->
                TextButton(onClick = {
                    if (action in setOf(Label.SHARE, Label.OPEN)) {
                        runCatching {
                            val uri = Uri.parse(state.artifacts.first().location)
                            val intent = if (action == Label.SHARE) {
                                Intent(Intent.ACTION_SEND).setType(context.contentResolver.getType(uri))
                                    .putExtra(Intent.EXTRA_STREAM, uri)
                            } else Intent(Intent.ACTION_VIEW).setDataAndType(uri, context.contentResolver.getType(uri))
                            context.startActivity(intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }.onFailure { workspace.problem(FailureCode.STORAGE) }
                    } else workspace.perform(state, action)
                }) { Text(strings[action]) }
            }
        }
        HorizontalDivider()
    }
}

@Composable
internal fun NavigationSymbol(page: Label) {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        fun point(x: Int, y: Int) = Offset(size.width * x / 24, size.height * y / 24)
        fun line(x: Int, y: Int, endX: Int, endY: Int) = drawLine(ink, point(x,y), point(endX,endY), 2.dp.toPx())
        when (page) {
            Label.HOME -> {
                line(2,11,12,3)
                line(12,3,22,11)
                line(5,9,5,21)
                line(19,9,19,21)
                line(5,21,19,21)
            }
            Label.TASKS -> {
                line(12,3,12,16)
                line(6,10,12,16)
                line(12,16,18,10)
                line(3,21,21,21)
            }
            Label.HISTORY -> {
                drawCircle(ink, radius = 9.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                line(12,6,12,12)
                line(12,12,17,15)
            }
            else -> {
                line(3,7,20,7)
                line(15,2,20,7)
                line(20,7,15,12)
                line(4,17,21,17)
                line(9,12,4,17)
                line(4,17,9,22)
            }
        }
    }
}

@Composable
private fun Configuration(workspace: Workspace, panel: Panel, strings: Strings) {
    val media = panel.item
    val options = panel.options
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(strings[Label.DOWNLOAD_SETTINGS], style = MaterialTheme.typography.headlineSmall) }
        if (panel.selection == null) {
            val links = WebLinks.parse(panel.text)
            item { Text(strings[Label.PRESETS] + " · " + links.size) }
            items(links.groupBy { it.website }.toList()) { (site, sources) ->
                Text("$site × " + sources.size + " · " + strings[(workspace.sites.value[site] ?: SitePreset()).quality.label])
            }
            item { Button({ workspace.submit() }, Modifier.fillMaxWidth(), enabled = !panel.submitting) { Text(strings[Label.ADD]) } }
            return@LazyColumn
        }
        panel.problem?.let { item { Text(strings.error(it)) } }
        if (panel.loading) item {
            Text(strings.stage(Stage.RESOLVING))
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            Text(strings[panel.options.quality.label] + " · " + (panel.options.format?.name ?: strings[Label.AUTO]))
            if (panel.canConfirmEarly) {
                Button({ workspace.confirmDefaults(!panel.useDefaults) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shapes = ButtonDefaults.shapes()) {
                    Text(strings[if (panel.useDefaults) Label.REVOKE_DEFAULTS else Label.USE_DEFAULTS])
                }
            }
        } else if (media == null && panel.problem != null) item {
            Button({ workspace.configure(panel.options.mediaIndex, panel.offset) }) { Text(strings[Label.RETRY]) }
        }
        else if (media != null) {
            item { Text(media.title ?: media.id, maxLines = 4, overflow = TextOverflow.Ellipsis) }
            if (media.entries.isNotEmpty()) {
                item { Text(strings[Label.GROUP]) }
                item {
                    FlowRow {
                        TextButton(onClick = workspace::selectPage) { Text(strings[Label.SELECT_PAGE]) }
                        if (panel.selected.isNotEmpty()) Button(onClick = { workspace.submit() }, enabled = !panel.submitting) {
                            Text("${strings[Label.SELECTED]} (${panel.selected.size})")
                        }
                        if (panel.offset > 0) TextButton(onClick = { workspace.configure(offset = panel.offset - 50) }) {
                            Text(strings[Label.PREVIOUS])
                        }
                        if (media.entries.size > 50) TextButton(onClick = { workspace.configure(offset = panel.offset + 50) }) {
                            Text(strings[Label.NEXT])
                        }
                    }
                }
                itemsIndexed(media.entries.take(50)) { index, item ->
                    val position = item.position ?: panel.offset + index + 1
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(position in panel.selected, onCheckedChange = { workspace.toggleEntry(position, item.id) })
                        TextButton(onClick = { workspace.configure(position) }) { Text(item.title ?: item.id) }
                    }
                }
            } else {
                if (media.type.kind == MediaKind.UNKNOWN) item { Text(strings[Label.UNKNOWN]) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strings[Label.QUALITY])
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Quality.entries.forEach { quality ->
                                FilterChip(options.quality == quality && options.streams.isEmpty(),
                                    onClick = { workspace.options(options.copy(quality = quality, streams = emptyList())) },
                                    label = { Text(strings[quality.label]) })
                            }
                        }
                        Button({ workspace.submit() }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            enabled = !panel.submitting, shapes = ButtonDefaults.shapes()) {
                            Text(strings[Label.ADD] + " · " + (options.format?.name ?: strings[Label.AUTO]))
                        }
                    }
                }
                item { Formats(workspace, panel, strings, false) }
                if (options.output(media) == OutputFormat.GIF) item { GifOptionsForm(workspace, options, strings) }
                item { Text(strings[Label.STREAM]) }
                item {
                    FilterChip(options.streams.isEmpty(), onClick = { workspace.options(options.copy(streams = emptyList())) },
                        label = { Text(strings[Label.AUTO]) })
                }
                items(media.streams.reversed()) { stream ->
                    FilterChip(stream.id in options.streams,
                        onClick = { workspace.options(options.copy(streams = listOf(stream.id))) },
                        label = { Text(stream.description()) })
                }
            }
        }
    }
}

@Composable
private fun Formats(workspace: Workspace, panel: Panel, strings: Strings, local: Boolean) {
    val options = panel.options
    val selected = options.format ?: if (local) OutputFormat.GIF else null
    Column {
        Text(strings[Label.PREVIEW])
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!local) FilterChip(selected == null, onClick = { workspace.options(options.copy(format = null)) },
                label = { Text(strings[Label.AUTO]) })
            for (format in OutputFormat.entries) {
                if (local && format == OutputFormat.SOURCE) continue
                FilterChip(selected == format, onClick = { workspace.options(options.copy(format = format)) },
                    label = { Text(if (format == OutputFormat.SOURCE) strings[Label.SOURCE] else format.name) })
            }
        }
        if (selected in setOf(OutputFormat.MP4, OutputFormat.MKV)) {
            Text(strings[Label.ENCODER])
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (encoder in listOf(AvcEncoder.AUTO) + panel.encoders) {
                    FilterChip(options.encoder == encoder, onClick = { workspace.options(options.copy(encoder = encoder)) },
                        label = { Text(encoder.name) })
                }
            }
        }
        if (!local && (selected == OutputFormat.GIF || (selected == null && panel.item?.type?.kind == MediaKind.ANIMATED_GIF))) {
            FilterChip(options.gif.keepSource, onClick = {
                workspace.options(options.copy(gif = options.gif.copy(keepSource = !options.gif.keepSource)))
            }, label = { Text(strings[Label.KEEP]) })
        }
    }
}

@Composable
private fun GifOptionsForm(workspace: Workspace, options: DownloadOptions, strings: Strings) {
    val gif = options.gif
    Column {
        for ((label, choices) in listOf(
            Label.LOOPS to listOf(0, 1, 2, 3, 5),
            Label.SIZE to listOf(null, 320, 480, 720, 1080), Label.FPS to listOf(null, 10, 15, 24, 30),
            Label.COLORS to listOf(32, 64, 128, 256),
        )) {
            Text(strings[label])
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                choices.forEach { number ->
                    val next = when (label) {
                        Label.LOOPS -> gif.copy(loops = requireNotNull(number))
                        Label.SIZE -> gif.copy(width = number)
                        Label.FPS -> gif.copy(fps = number)
                        else -> gif.copy(colors = requireNotNull(number))
                    }
                    FilterChip(gif == next, onClick = { workspace.options(options.copy(gif = next)) },
                        label = { Text(number?.toString() ?: strings[Label.AUTO]) })
                }
            }
        }
    }
}
