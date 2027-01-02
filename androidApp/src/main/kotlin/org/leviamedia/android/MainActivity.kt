// SPDX-License-Identifier: GPL-3.0-only

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class)

package org.leviamedia.android

import android.app.Application
import android.content.*
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.*
import org.leviamedia.core.*
import org.leviamedia.core.Strings
import org.leviamedia.local.*

class LeviaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Application.getProcessName().endsWith(":playback")) {
            android.webkit.WebView.setDataDirectorySuffix("douyin_playback")
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val queue by lazy { scope.async { createQueue(this@LeviaApplication) } }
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
                        val queue = (application as LeviaApplication).queue.await()
                        workspace = Workspace(scope, queue, preferences.getString("arguments", "").orEmpty(),
                            preferences.getString("presets", "{}") ?: "{}",
                            initialGif = preferences.getString("gif", "{}") ?: "{}",
                            saveGif = { preferences.edit().putString("gif", it).apply() },
                            preconnect = true, initialAudio = preferences.getString("audio", "{}") ?: "{}",
                            saveAudio = { preferences.edit().putString("audio", it).apply() }, savePresets = { preferences.edit().putString("presets", it).apply() }) { value ->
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
                    LeviaApp(current, strings, incoming != null, ::finish, showLog) {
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
private fun LeviaApp(workspace: Workspace, strings: Strings, shared: Boolean, close: () -> Unit,
    showLog: (LogText) -> Unit, settings: @Composable ColumnScope.() -> Unit) {
    val updates = workspace.queue.updates
    LaunchedEffect(updates) { updates.start(BuildConfig.VERSION_NAME, true) }
    val updateState by updates.state.collectAsState()
    val newer = updateState.release?.takeIf { it.available }
    val panel by workspace.panel.collectAsState()
    val tasks by workspace.queue.states.collectAsState()
    DisposableEffect(workspace) { onDispose { workspace.cancelPreview() } }
    val context = LocalContext.current
    BackHandler(panel.page != Label.HOME) { workspace.navigate(Label.HOME) }
    val active = tasks.any { it.stage.isActive }
    LaunchedEffect(active) {
        if (active) {
            runCatching { context.startForegroundService(Intent(context, TransferService::class.java)) }
                .onFailure { workspace.problem(FailureCode.INTERRUPTED) }
        }
    }
    Scaffold(topBar = {
        if (newer != null && panel.page != Label.ABOUT && panel.page != Label.HOME) {
            TextButton({ workspace.navigate(Label.ABOUT) }, Modifier.fillMaxWidth().statusBarsPadding()) {
                Text("Levia · " + strings[Label.NEW_VERSION] + " " + newer.tag)
            }
        }
    }, bottomBar = {
        Box(Modifier.fillMaxWidth().windowInsetsPadding(ShortNavigationBarDefaults.windowInsets)
            .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 12.dp),
            contentAlignment = Alignment.Center) {
            PageNavigation(panel.page, strings, workspace::navigate)
        }
    }) { inset ->
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(panel.page, Modifier.padding(inset).consumeWindowInsets(inset).imePadding(),
                transitionSpec = { fadeIn() togetherWith fadeOut() }) { page ->
                val visible = tasks.forPage(page)
                if (page == Label.HOME) {
                    DownloadHome(workspace, panel, strings, shared, close, showLog, newer?.tag)
                    return@AnimatedContent
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Text(strings[page], style = MaterialTheme.typography.headlineLarge)
                    }
                    panel.problem?.let { problem -> item { Text(strings.error(problem), color = MaterialTheme.colorScheme.error) } }
                    when (page) {
                        Label.ABOUT -> item { About(workspace, strings) }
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
            // Slide the entire sheet behind the floating tabs, including the system navigation inset.
            AnimatedVisibility(
                visible = panel.page == Label.HOME,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(320)) { it },
                exit = slideOutVertically(tween(240)) { it },
            ) {
                RecentSheet(inset.calculateBottomPadding(), workspace, strings, tasks.forPage(Label.HOME), panel.configuring) {
                    TaskRow(workspace, it, strings, showLog)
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
        val attachments = state.artifacts.drop(1) + state.previousArtifacts
        for (artifact in attachments) {
            TextButton(onClick = {
                runCatching {
                    val uri = Uri.parse(artifact.location)
                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, context.contentResolver.getType(uri))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }.onFailure { workspace.problem(FailureCode.STORAGE) }
            }) { Text(artifact.name) }
        }
        if (state.canReselect) {
            var quality by remember(state.spec.id, state.spec.options.quality) {
                mutableStateOf(state.spec.options.quality.takeUnless { it == Quality.AUDIO } ?: Quality.BEST)
            }
            Text(strings[Label.REDOWNLOAD])
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (option in Quality.entries - Quality.AUDIO) FilterChip(quality == option, { quality = option }, label = { Text(strings[option.label]) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (format in outputs.filterNot { state.spec.source.website == Website.DOUYIN && it == OutputFormat.GIF }) TextButton({ workspace.redownload(state, format, quality) }) { Text(format.title) }
            }
        }
        Text(state.failure?.let { strings.error(it) } ?: strings.stage(state.stage) + state.metrics())
        org.leviamedia.ui.GifStatus(workspace, state, strings)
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
            if (state.stage == Stage.FAILED && !tracing && !state.retired) {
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
private fun PageNavigation(current: Label, strings: Strings, navigate: (Label) -> Unit) {
    val pages = listOf(Label.HOME, Label.TASKS, Label.HISTORY, Label.SETTINGS)
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val longestLabel = pages.maxOf {
        measurer.measure(strings[it], style.copy(fontWeight = FontWeight.Bold), maxLines = 1).size.width
    }
    val inlineWidth = with(density) { longestLabel.toDp() } + 24.dp + 6.dp + 20.dp
    Surface(shape = CircleShape, color = colors.surfaceContainerHigh, shadowElevation = 6.dp) {
        BoxWithConstraints(Modifier.widthIn(max = 360.dp).fillMaxWidth().padding(4.dp)) {
            val compact = maxWidth / pages.size < inlineWidth
            val iconWidth = minOf(56.dp, ((maxWidth - inlineWidth) / (pages.size - 1)).coerceAtLeast(48.dp))
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                pages.forEach { page ->
                    val selected = current == page
                    val showLabel = selected || !compact
                    val title = strings[page]
                    val width = if (showLabel) Modifier.weight(1f) else Modifier.width(iconWidth)
                    val interaction = remember(page) { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        if (pressed) 0.86f else if (selected) 1.08f else 0.92f,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    )
                    Box(width.height(56.dp).selectable(
                        selected = selected, role = Role.Tab, interactionSource = interaction, indication = null,
                        onClick = { if (!selected) navigate(page) },
                    ),
                        contentAlignment = Alignment.Center) {
                        val ink = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
                        CompositionLocalProvider(LocalContentColor provides ink) {
                            val highlight = when {
                                selected -> colors.secondaryContainer
                                pressed -> colors.primary.copy(alpha = 0.08f)
                                else -> androidx.compose.ui.graphics.Color.Transparent
                            }
                            Row(Modifier.height(40.dp).background(highlight, CircleShape).padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                NavigationSymbol(page, Modifier.scale(scale).semantics {
                                    if (!showLabel) contentDescription = title
                                })
                                if (showLabel) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(title, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NavigationSymbol(page: Label, modifier: Modifier = Modifier) {
    val ink = LocalContentColor.current
    Canvas(modifier.size(24.dp)) {
        fun point(x: Int, y: Int) = Offset(size.width * x / 24, size.height * y / 24)
        fun line(x: Int, y: Int, endX: Int, endY: Int) = drawLine(ink, point(x,y), point(endX,endY), 2.dp.toPx(), cap = StrokeCap.Round)
        when (page) {
            Label.ABOUT -> {
                drawCircle(ink, radius = 9.dp.toPx(), style = Stroke(2.dp.toPx()))
                drawCircle(ink, radius = 1.25.dp.toPx(), center = point(12,8))
                line(12,12,12,16)
            }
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
            Label.SETTINGS -> {
                line(3,7,5,7)
                line(13,7,21,7)
                drawCircle(ink, 3.dp.toPx(), point(9,7), style = Stroke(2.dp.toPx()))
                line(3,17,11,17)
                line(19,17,21,17)
                drawCircle(ink, 3.dp.toPx(), point(15,17), style = Stroke(2.dp.toPx()))
            }
            Label.HISTORY -> {
                drawCircle(ink, radius = 9.dp.toPx(), style = Stroke(2.dp.toPx()))
                line(12,6,12,12)
                line(12,12,17,15)
            }
            else -> Unit
        }
    }
}

@Composable
internal fun Configuration(workspace: Workspace, panel: Panel, strings: Strings) {
    val media = panel.item
    val options = panel.options
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(strings[Label.DOWNLOAD_SETTINGS], style = MaterialTheme.typography.headlineSmall) }
        if (panel.selection == null) {
            val links = WebLinks.parse(panel.text)
            item { Text(strings[Label.PRESETS] + " · " + links.size) }
            items(links.groupBy { it.website }.toList()) { (site, sources) ->
                val preset = workspace.sites.value[site] ?: site.defaultPreset()
                Text("$site × ${sources.size} · ${strings[preset.quality.label]} · ${preset.format?.title ?: strings[Label.AUTO]}")
            }
            item { Button({ workspace.submit() }, Modifier.fillMaxWidth(), enabled = !panel.submitting) { Text(strings[Label.ADD]) } }
            return@LazyColumn
        }
        panel.problem?.let { item { Text(strings.error(it)) } }
        if (panel.problem != null && panel.item == null && panel.selection?.website == Website.DOUYIN)
            item { ParserActions(workspace, panel, strings) }
        if (panel.selection?.website == Website.BILIBILI)
            item { BiliIdentity(workspace, panel, strings) }
        if (panel.loading) item {
            Text(strings.stage(Stage.RESOLVING))
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            Text(strings[panel.options.quality.label] + " · " + (panel.options.format?.title ?: strings[Label.AUTO]))
            if (panel.canConfirmEarly) {
                Button({ workspace.confirmDefaults(!panel.useDefaults) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shapes = ButtonDefaults.shapes()) {
                    Text(strings[if (panel.useDefaults) Label.REVOKE_DEFAULTS else Label.USE_DEFAULTS])
                }
            }
        } else if (media == null && panel.problem != null && panel.selection?.website != Website.DOUYIN) item {
            Button({ workspace.configure(panel.options.mediaIndex, panel.offset) }) { Text(strings[Label.RETRY]) }
        }
        else if (media != null) {
            item { Text(media.title ?: media.id, maxLines = 4, overflow = TextOverflow.Ellipsis) }
            if (media.album || media.entries.isNotEmpty()) {
                item { Text(strings[Label.GROUP]) }
                item {
                    FlowRow {
                        TextButton(enabled = panel.canToggle, onClick = workspace::selectPage) { Text(strings[panel.selectionLabel]) }
                        if (panel.selected.isNotEmpty()) Button(onClick = { workspace.submit() }, enabled = !panel.submitting) {
                            Text("${strings[Label.SELECTED]} (${panel.selected.size})")
                        }
                        if (panel.offset > 0) TextButton(onClick = { workspace.configure(offset = panel.offset - 50) }) {
                            Text(strings[Label.PREVIOUS])
                        }
                        if (!media.album && media.entries.size > 50) TextButton(onClick = { workspace.configure(offset = panel.offset + 50) }) {
                            Text(strings[Label.NEXT])
                        }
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(panel.selected[position] == item.id, enabled = item.available && !panel.submitting, onCheckedChange = { workspace.toggleEntry(position, item.id) })
                        TextButton(onClick = { workspace.configure(position) }) { Text(item.title ?: item.id) }
                    }
                }
            } else {
                strings.douyinMerge(media, options)?.let { note -> item { Text(note) } }
                if (media.website == Website.DOUYIN && media.streams.none { it.watermark == Watermark.CLEAN })
                    item { Text(strings[Label.NO_CLEAN]) }
                if (media.type.kind == MediaKind.UNKNOWN) item { Text(strings[Label.UNKNOWN]) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strings[Label.QUALITY])
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Quality.entries.forEach { quality ->
                                FilterChip(options.quality == quality && options.streams.isEmpty(),
                                    onClick = { workspace.options(options.withQuality(quality)) },
                                    label = { Text(strings[quality.label]) })
                            }
                        }
                        Button({ workspace.submit() }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            enabled = !panel.submitting && (options.output(media) != OutputFormat.GIF ||
                                panel.gifDraft == null || panel.gifDraft?.value != null), shapes = ButtonDefaults.shapes()) {
                            Text(strings[Label.ADD] + " · " + options.previewFormat(media).let { if (it == OutputFormat.SOURCE) strings[Label.AUTO] else it.title })
                        }
                    }
                }
                item { Formats(workspace, panel, strings) }
                if (options.output(media) == OutputFormat.GIF) item {
                    org.leviamedia.ui.GifEditor(panel.gifDraft ?: GifDraft(options.gif), strings, workspace::editGif)
                }
                item { Text(strings[if (media.subtitles.isEmpty()) Label.NO_SUBS else Label.SUBTITLES]) }
                if (media.subtitles.isNotEmpty()) item {
                    FilterChip(options.subtitle == null, { workspace.options(options.copy(subtitle = null)) },
                        label = { Text(strings[Label.OFF]) })
                }
                items(media.subtitles) { track ->
                    FilterChip(options.subtitle == track, { workspace.options(options.copy(subtitle = track)) },
                        label = { Text(track.description(strings)) })
                }
                item { Text(strings[Label.STREAM]) }
                item {
                    FilterChip(options.streams.isEmpty(), onClick = { workspace.options(options.copy(streams = emptyList())) },
                        label = { Text(strings[Label.AUTO]) })
                }
                items(media.choices(options)) { stream ->
                    FilterChip(stream.id in options.streams,
                        onClick = { workspace.options(options.withStream(stream)) },
                        label = { Text(stream.display(media.website, strings)) })
                }
            }
        }
    }
}

@Composable
private fun Formats(workspace: Workspace, panel: Panel, strings: Strings) {
    val options = panel.options
    val selected = options.format
    Column {
        Text(strings[Label.PREVIEW])
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected == null, onClick = { workspace.options(options.withFormat(null)) },
                label = { Text(strings[Label.AUTO]) })
            for (format in outputs.filterNot { panel.selection?.website == Website.DOUYIN && it == OutputFormat.GIF }) {
                FilterChip(selected == format, onClick = { workspace.options(options.withFormat(format)) },
                    label = { Text(format.title) })
            }
        }
        if (panel.item?.let { options.output(it) } == OutputFormat.GIF) {
            FilterChip(options.gif.keepSource, onClick = {
                workspace.options(options.copy(gif = options.gif.copy(keepSource = !options.gif.keepSource)))
            }, label = { Text(strings[Label.KEEP]) })
        }
    }
}
