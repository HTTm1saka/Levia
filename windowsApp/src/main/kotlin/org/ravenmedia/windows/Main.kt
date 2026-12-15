// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import javax.imageio.ImageIO
import androidx.compose.ui.window.*
import java.awt.Desktop
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.*
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.*
import java.util.Locale
import java.util.prefs.Preferences
import javax.swing.JFileChooser
import javax.swing.UIManager
import kotlinx.coroutines.*
import org.ravenmedia.core.*
import org.ravenmedia.local.*

private val preferences = Preferences.userRoot().node("org/ravenmedia/desktop")
private fun destination(): Path = Path.of(preferences.get("folder",
    Path.of(System.getProperty("user.home"), "Downloads", "Raven").toString()))

fun main() {
    val root = Files.createDirectories(Path.of(System.getenv("LOCALAPPDATA"), "Raven"))
    FileChannel.open(root.resolve("app.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
        val lock = channel.tryLock() ?: return
        lock.use {
            val pipeline = Pipeline(Files.createDirectories(root.resolve("work")), components(root),
                WindowsFiles(::destination)) { source, target ->
                Files.copy(Path.of(source), target, StandardCopyOption.REPLACE_EXISTING)
            }
            TaskQueue(ProtectedTasks(WindowsTasks(root.resolve("tasks.db")), WindowsProtection), pipeline, 3).use { queue ->
                application(exitProcessOnExit = false) {
                    val image = remember { ImageIO.read(WindowsTasks::class.java.getResource("/raven.png")) }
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
                            savePresets = { preferences.put("presets", it) }) {
                            preferences.put("arguments", it)
                        } }
                        DisposableEffect(window) {
                            val integration = DesktopShell(window, image, {
                                visible = true
                                window.extendedState = window.extendedState and java.awt.Frame.ICONIFIED.inv()
                                window.toFront()
                            }, { currentExit() })
                            shell = integration
                            registered = integration.register()
                            onDispose { integration.close() }
                        }
                        val tasks by queue.states.collectAsState()
                        LaunchedEffect(shell, tasks, strings, notifications, visible) {
                            shell?.update(tasks, strings, notifications)
                        }
                        RavenWindow(workspace, language, { language = it }) {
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

private val navigation = listOf(Label.HOME to "\uE80F", Label.TASKS to "\uE896", Label.HISTORY to "\uE81C",
    Label.CONVERT to "\uE8AB", Label.SETTINGS to "\uE713")

@Composable
private fun WindowScope.RavenWindow(workspace: Workspace, language: String, changeLanguage: (String) -> Unit,
    shellSettings: @Composable () -> Unit) {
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
                    if (workspace.panel.value.page == Label.CONVERT && event.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                        val files = event.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<*>
                        workspace.submit((files.single() as File).absolutePath)
                    } else {
                        val text = event.transferable.getTransferData(DataFlavor.stringFlavor) as String
                        workspace.navigate(Label.HOME)
                        workspace.receive(text)
                    }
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
                            val offset by animateDpAsState((navigation.indexOfFirst { it.first == panel.page } * 46 + 10).dp,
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
                            if (panel.problem != null) item { Text(strings.error(panel.problem!!)) }
                            when (page) {
                                Label.HOME -> {
                                    item { LinkInput(workspace, panel, strings) }
                                    item { Text(strings[Label.RECENT], fontSize = 20.sp) }
                                }
                                Label.CONVERT -> item {
                                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                        Text(strings[Label.LOCAL])
                                        FormatSettings(panel, workspace, strings, true)
                                        if ((panel.options.format ?: OutputFormat.GIF) == OutputFormat.GIF) {
                                            GifSettings(panel.options, workspace, strings)
                                        }
                                        Command(strings[Label.CHOOSE], true) {
                                            val picker = FileDialog(window as java.awt.Frame, strings[Label.CHOOSE], FileDialog.LOAD)
                                            picker.isVisible = true
                                            picker.files.firstOrNull()?.let { workspace.submit(it.absolutePath) }
                                            picker.dispose()
                                        }
                                    }
                                }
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
private fun LinkInput(workspace: Workspace, panel: Panel, strings: Strings) {
    val theme = LocalFluent.current
    BasicTextField(panel.text, workspace::input, textStyle = TextStyle(color = theme.ink, fontSize = 16.sp, fontFamily = Segoe),
        cursorBrush = SolidColor(theme.accent), maxLines = 6,
        modifier = Modifier.fillMaxWidth().heightIn(min = 102.dp).border(1.dp, theme.edge).padding(12.dp),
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
        if (state.softwareFallback) Text(strings[Label.FALLBACK])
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
