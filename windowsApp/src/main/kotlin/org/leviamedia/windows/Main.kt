// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import javax.imageio.ImageIO
import androidx.compose.ui.window.*
import java.awt.Desktop
import java.awt.Dimension
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.*
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.*
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.prefs.Preferences
import javax.swing.JFileChooser
import javax.swing.UIManager
import kotlinx.coroutines.*
import org.leviamedia.core.*
import org.leviamedia.local.*

private val preferences by lazy { Preferences.userRoot().node("org/ravenmedia/desktop") }
private fun destination(): Path = Path.of(preferences.get("folder",
    Path.of(System.getProperty("user.home"), "Downloads", "Raven").toString()))

fun main() {
    val root = Files.createDirectories(Path.of(System.getenv("LOCALAPPDATA"), "Raven"))
    FileChannel.open(root.resolve("app.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
        // Closing the channel releases its lock, including failed startup.
        if (channel.tryLock() == null) {
            Files.setLastModifiedTime(root.resolve("app.lock"), java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()))
            return
        }
        QuickEntry.start(preferences).use { entry ->
            // Decode the icon and initialize AWT while SQLite restores the task list.
            val appImage = CompletableFuture.supplyAsync {
                Toolkit.getDefaultToolkit()
                ImageIO.read(WindowsTasks::class.java.getResource("/levia.png"))
            }
            val pipeline = Pipeline(Files.createDirectories(root.resolve("work")), components(root),
                WindowsFiles(::destination), DouyinCookies(root.resolve("douyin.dat"), WindowsProtection),
                SiteCookies(Website.BILIBILI, root.resolve("bilibili.dat"), WindowsProtection))
            TaskQueue(ProtectedTasks(WindowsTasks(root.resolve("tasks.db")), WindowsProtection), pipeline, 3, appBuild = displayVersion,
                lookupLog = LookupLog(root.resolve("lookups.dat"), WindowsProtection)).use { queue ->
                if (entry?.cancelled() == true) return
                application(exitProcessOnExit = false) {
                    val image = remember { appImage.join() }
                    val icon = remember { BitmapPainter(image.toComposeImageBitmap()) }
                    var visible by remember { mutableStateOf(true) }
                    var shell by remember { mutableStateOf<DesktopShell?>(null) }
                    var registered by remember { mutableStateOf(false) }
                    var background by remember { mutableStateOf(preferences.getBoolean("background", false)) }
                    var notifications by remember { mutableStateOf(preferences.getBoolean("notifications", false)) }
                    var language by remember { mutableStateOf(preferences.get("language", Locale.getDefault().language)) }
                    val strings = remember(language) { Strings(language == "zh") }
                    val requestExit = {
                        if (shell?.confirmExit(strings, queue.states.value) != false) exitApplication()
                    }
                    val currentExit by rememberUpdatedState(requestExit)
                    Window(onCloseRequest = {
                        if (background && registered) visible = false else currentExit()
                    }, visible = visible, title = strings.appName, icon = icon,
                        state = rememberWindowState(width = 960.dp, height = 690.dp)) {
                        window.minimumSize = Dimension(640, 460)
                        val scope = rememberCoroutineScope()
                        val workspace = remember { Workspace(scope, queue, preferences.get("arguments", ""), preferences.get("presets", "{}"),
                            initialGif = preferences.get("gif", "{}"), saveGif = { preferences.put("gif", it) },
                            initialAudio = preferences.get("audio", "{}"), saveAudio = { preferences.put("audio", it) },
                            savePresets = { preferences.put("presets", it) }) {
                            preferences.put("arguments", it)
                        } }
                        var resumeTyping by remember { mutableStateOf(false) }
                        LaunchedEffect(window) {
                            if (entry != null) {
                                while (!window.isShowing) delay(10)
                                withFrameNanos { }
                                if (!entry.transfer(workspace)) exitApplication()
                                resumeTyping = entry.resumeTyping
                            }
                        }
                        val restore = {
                            visible = true
                            window.extendedState = window.extendedState and java.awt.Frame.ICONIFIED.inv()
                            window.toFront()
                        }
                        LaunchedEffect(window) { listenForLaunch(root, restore) }
                        DisposableEffect(window) {
                            val integration = DesktopShell(window, image, restore, { currentExit() })
                            shell = integration
                            registered = integration.register()
                            onDispose { integration.close() }
                        }
                        val tasks by queue.states.collectAsState()
                        LaunchedEffect(shell, tasks, strings, notifications, visible) {
                            shell?.update(tasks, strings, notifications)
                        }
                        LeviaWindow(workspace, language, { language = it }, resumeTyping, { resumeTyping = false }) {
                            if (registered) {
                                Command(strings[Label.TRAY], background) {
                                    background = !background
                                    preferences.putBoolean("background", background)
                                }
                                Command(strings[Label.COMPLETION], notifications) {
                                    notifications = !notifications
                                    preferences.putBoolean("notifications", notifications)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// A second launcher touches only the lock in this profile. A blocked directory
// watch consumes no polling cycles while the window is hidden in the tray.
private suspend fun listenForLaunch(root: Path, restore: () -> Unit) {
    val signal = Path.of("app.lock")
    try {
        root.fileSystem.newWatchService().use { watcher ->
            root.register(watcher, StandardWatchEventKinds.ENTRY_MODIFY)
            while (true) {
                val key = runInterruptible(Dispatchers.IO) { watcher.take() }
                if (key.pollEvents().any { it.context() == signal }) restore()
                if (!key.reset()) break
            }
        }
    } catch (_: java.io.IOException) {
        // The tray's Open command is still available if watching isn't supported.
    }
}

private val navigation = listOf(Label.HOME to "\uE80F", Label.TASKS to "\uE896", Label.HISTORY to "\uE81C",
    Label.SETTINGS to "\uE713")

@Composable
private fun WindowScope.LeviaWindow(workspace: Workspace, language: String, changeLanguage: (String) -> Unit,
    resumeTyping: Boolean, onResumed: () -> Unit, shellSettings: @Composable () -> Unit) {
    val updates = workspace.queue.updates
    LaunchedEffect(updates) { updates.start(displayVersion, false) }
    val updateState by updates.state.collectAsState()
    val newer = updateState.release?.takeIf { it.status == Label.NEW_VERSION }
    val panel by workspace.panel.collectAsState()
    val tasks by workspace.queue.states.collectAsState()
    val system = remember { systemTheme() }
    val strings = remember(language) { Strings(language == "zh") }
    var mode by remember { mutableStateOf(preferences.get("mode", Label.SYSTEM.name)) }
    var reduce by remember { mutableStateOf(preferences.getBoolean("reduce", false)) }
    val theme = system.copy(dark = when (mode) {
        Label.DARK.name -> true
        Label.LIGHT.name -> false
        else -> system.dark
    }, reduced = system.reduced || reduce)
    var folder by remember { mutableStateOf(destination().toString()) }
    DisposableEffect(window) {
        val target = DropTarget(window, object : DropTargetAdapter() {
            override fun drop(event: DropTargetDropEvent) {
                event.acceptDrop(DnDConstants.ACTION_COPY)
                val success = runCatching {
                    require(event.isDataFlavorSupported(DataFlavor.stringFlavor))
                    val text = event.transferable.getTransferData(DataFlavor.stringFlavor) as String
                    workspace.navigate(Label.HOME)
                    workspace.receive(text)
                }.isSuccess
                event.dropComplete(success)
            }
        })
        onDispose { target.isActive = false }
    }
    CompositionLocalProvider(LocalFluent provides theme, LocalContentColor provides theme.ink) {
        ProvideTextStyle(TextStyle(color = theme.ink, fontSize = 14.sp, fontFamily = Segoe)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(theme.surface)) {
                var expanded by remember { mutableStateOf(true) }
                val open = expanded && maxWidth >= 760.dp
                val width by animateDpAsState(if (open) 192.dp else 48.dp, tween(theme.duration(200)))
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxHeight().width(width).background(theme.rail)) {
                        Command(strings[Label.MENU], modifier = Modifier.fillMaxWidth().height(54.dp),
                            icon = "\uE700", showText = false, quiet = true) { expanded = !expanded }
                        Box {
                            val offset by animateDpAsState((navigation.indexOfFirst { it.first == (if (panel.page == Label.ABOUT) Label.SETTINGS else panel.page) } * 46 + 10).dp,
                                tween(theme.duration(200)))
                            Box(Modifier.offset(y = offset).width(4.dp).height(26.dp).background(theme.accent))
                            Column {
                                navigation.forEach { (page, icon) ->
                                    Command(strings[page], modifier = Modifier.fillMaxWidth().height(46.dp),
                                        icon = icon, showText = width > 145.dp, quiet = true) { workspace.navigate(page) }
                                }
                            }
                        }
                    }
                    AnimatedContent(panel.page, transitionSpec = {
                        val duration = theme.duration(210)
                        (fadeIn(tween(duration)) + slideInHorizontally(tween(duration)) { it / 24 })
                            .togetherWith(fadeOut(tween(duration / 2)))
                    }) { page ->
                        val visible = tasks.forPage(page)
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(32.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            item { Text(strings[page], fontSize = 30.sp) }
                            if (newer != null && page != Label.ABOUT) item {
                                Command("Levia · " + strings[Label.NEW_VERSION] + " " + newer.tag, true) {
                                    workspace.navigate(Label.ABOUT)
                                }
                            }
                            if (panel.problem != null) item { Text(strings.error(panel.problem!!)) }
                            when (page) {
                                Label.HOME -> {
                                    item { LinkInput(workspace, panel, strings, resumeTyping, onResumed) }
                                    item { Text(strings[Label.RECENT], fontSize = 20.sp) }
                                }
                                Label.ABOUT -> item { About(workspace, strings) }
                                Label.SETTINGS -> item {
                                    Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
                                        Text(strings[Label.APPEARANCE], fontSize = 20.sp)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(Label.SYSTEM, Label.LIGHT, Label.DARK).forEach {
                                                Command(strings[it], mode == it.name) {
                                                    mode = it.name
                                                    preferences.put("mode", mode)
                                                }
                                            }
                                        }
                                        Command(strings[Label.MOTION], reduce) {
                                            reduce = !reduce
                                            preferences.putBoolean("reduce", reduce)
                                        }
                                        shellSettings()
                                        Text(strings[Label.LANGUAGE], fontSize = 20.sp)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf("zh" to "简体中文", "en" to "English").forEach { (key, text) ->
                                                Command(text, language == key) { changeLanguage(key); preferences.put("language", key) }
                                            }
                                        }
                                        SiteForm(workspace, strings)
                                        EngineForm(workspace, strings)
                                        DiagnosticsForm(workspace, strings)
                                        Text(folder)
                                        Command(strings[Label.LOCATION]) {
                                            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
                                            val chooser = JFileChooser(folder).apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
                                            if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
                                                folder = chooser.selectedFile.absolutePath
                                                preferences.put("folder", folder)
                                            }
                                        }
                                        Command(strings[Label.ABOUT]) { workspace.navigate(Label.ABOUT) }
                                    }
                                }
                                else -> Unit
                            }
                            if (page in listOf(Label.HOME, Label.HISTORY, Label.TASKS) && visible.isEmpty()) {
                                item { Text(strings[Label.EMPTY], color = theme.secondary) }
                            }
                            items(visible, key = { it.spec.id }) { state ->
                                TaskRow(workspace, state, strings, if (theme.reduced) Modifier else Modifier.animateItem())
                            }
                        }
                    }
                }
                AnimatedVisibility(panel.selection != null,
                    enter = fadeIn(tween(theme.duration(160))) + slideInHorizontally(tween(theme.duration(240))) { it / 4 },
                    exit = fadeOut(tween(theme.duration(130))) + slideOutHorizontally(tween(theme.duration(170))) { it / 4 },
                    modifier = Modifier.align(Alignment.CenterEnd)) {
                    Details(workspace, panel, strings)
                }
            }
        }
    }
}

@Composable
private fun LinkInput(workspace: Workspace, panel: Panel, strings: Strings, resumeTyping: Boolean, onResumed: () -> Unit) {
    val theme = LocalFluent.current
    val focus = remember { FocusRequester() }
    var field by remember { mutableStateOf(TextFieldValue(panel.text)) }
    LaunchedEffect(resumeTyping, panel.text) {
        if (resumeTyping && panel.text.isNotEmpty()) {
            field = TextFieldValue(panel.text, TextRange(panel.text.length))
            focus.requestFocus()
            onResumed()
        }
    }
    BasicTextField(field.copy(text = panel.text), { value ->
        field = value
        if (value.text != panel.text) workspace.input(value.text)
    }, textStyle = TextStyle(color = theme.ink, fontSize = 16.sp, fontFamily = Segoe),
        cursorBrush = SolidColor(theme.accent), maxLines = 6,
        modifier = Modifier.focusRequester(focus).fillMaxWidth().heightIn(min = 102.dp).border(1.dp, theme.edge).padding(12.dp),
        decorationBox = { field ->
            if (panel.text.isEmpty()) Text(strings[Label.LINK], color = theme.secondary)
            field()
        })
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Command(strings[Label.QUICK], true, icon = "\uE896") { workspace.submit() }
        Command(strings[Label.DETAILS]) { workspace.configure() }
        Command(strings[Label.PASTE], icon = "\uE77F") {
            runCatching { Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as String }
                .onSuccess(workspace::receive).onFailure { workspace.problem(FailureCode.INVALID_LINK) }
        }
    }
}

@Composable
private fun TaskRow(workspace: Workspace, state: TaskState, strings: Strings, modifier: Modifier) {
    val theme = LocalFluent.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(state.label(), fontSize = 16.sp)
        val checks by workspace.fileChecks.collectAsState()
        checks[state.spec.id]?.let { Text(strings[it], color = theme.secondary) }
        val attachments = state.artifacts.drop(1) + state.previousArtifacts
        for (artifact in attachments) {
            Command(artifact.name) {
                runCatching { Desktop.getDesktop().open(File(artifact.location)) }
                    .onFailure { workspace.problem(FailureCode.STORAGE) }
            }
        }
        if (state.canReselect) {
            var quality by remember(state.spec.id, state.spec.options.quality) {
                mutableStateOf(state.spec.options.quality.takeUnless { it == Quality.AUDIO } ?: Quality.BEST)
            }
            Text(strings[Label.REDOWNLOAD])
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (option in Quality.entries - Quality.AUDIO) Command(strings[option.label], quality == option) { quality = option }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (format in outputs.filterNot { state.spec.source.website == Website.DOUYIN && it == OutputFormat.GIF }) Command(format.title) { workspace.redownload(state, format, quality) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val detail = state.failure?.let { strings.error(it) } ?: strings.stage(state.stage) + state.metrics()
            Text(detail, Modifier.weight(1f), color = theme.secondary)
            if (state.stage == Stage.COMPLETED) {
                Command(strings[Label.FOLDER]) {
                    runCatching { Desktop.getDesktop().open(File(state.artifacts.first().location).parentFile) }
                        .onFailure { workspace.problem(FailureCode.STORAGE) }
                }
            }
            state.actions().forEach { action ->
                Command(strings[action]) {
                    if (action == Label.OPEN) {
                        runCatching { Desktop.getDesktop().open(File(state.artifacts.first().location)) }
                            .onFailure { workspace.problem(FailureCode.STORAGE) }
                    } else workspace.perform(state, action)
                }
            }
        }
        org.leviamedia.ui.GifStatus(workspace, state, strings)
        val progress = state.progress?.fraction
        if (progress != null) {
            val fraction by animateFloatAsState(progress, tween(theme.duration(120)))
            LinearProgressIndicator(fraction, Modifier.fillMaxWidth(), theme.accent)
        } else if (state.stage in listOf(Stage.DOWNLOADING, Stage.CONVERTING, Stage.RESOLVING, Stage.MERGING) && !theme.reduced) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), theme.accent)
        }
        Divider(color = theme.edge)
    }
}
