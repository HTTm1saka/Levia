// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.leviamedia.android

import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.leviamedia.core.*
import org.leviamedia.core.Strings
import org.leviamedia.local.*

internal fun decodePoster(bytes: ByteArray?, width: Int): Bitmap? {
    if (bytes == null || bytes.size !in 1..2_097_152) return null
    val opts = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        inSampleSize = 1
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    if (opts.outWidth !in 1..16384 || opts.outHeight !in 1..16384) return null
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > width * 2) opts.inSampleSize *= 2
    opts.inJustDecodeBounds = false
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

@Composable
internal fun RecordCover(workspace: Workspace, state: TaskState, strings: Strings) {
    val resolver = LocalContext.current.contentResolver
    val artifact = state.artifacts.firstOrNull()?.location
    val key = state.spec.id
    val cover by produceState<Bitmap?>(null, key, artifact, state.stage == Stage.QUEUED || state.stage == Stage.RESOLVING) {
        value = withContext(Dispatchers.IO) {
            runCatching { decodePoster(workspace.queue.cover(state.spec), 300) }.getOrNull()
                ?: artifact?.let { path ->
                    runCatching {
                        val uri = Uri.parse(path)
                        if (uri.scheme == "content" && uri.authority == "media")
                            resolver.loadThumbnail(uri, Size(320, 180), null) else null
                    }.getOrNull()
                }
        }
    }
    cover?.let {
        Image(it.asImageBitmap(), strings[Label.ARTWORK],
            Modifier.width(104.dp).aspectRatio(16f / 9).clip(MaterialTheme.shapes.medium),
            contentScale = ContentScale.Crop)
    }
}

@Composable
internal fun DownloadHome(
    workspace: Workspace, panel: Panel, strings: Strings, recent: List<TaskState>, shared: Boolean,
    close: () -> Unit, showLog: (LogText) -> Unit, newVersion: String?, row: @Composable (TaskState) -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme

    val poster by key(panel.poster) {
        produceState<Bitmap?>(null) {
            value = withContext(Dispatchers.IO) { runCatching { decodePoster(panel.poster, 1080) }.getOrNull() }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val height = maxHeight
        val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            if (!imeOpen || height >= 300.dp) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(strings.appName, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (shared) TextButton(onClick = close) { Text(strings[Label.CANCEL]) }
                TextButton(onClick = { workspace.navigate(Label.SETTINGS) }) { Text(strings[Label.SETTINGS]) }
                val description = if (newVersion == null) strings[Label.ABOUT_UPDATES]
                    else strings[Label.ABOUT_UPDATES] + ", " + strings[Label.NEW_VERSION] + " " + newVersion
                IconButton(onClick = { workspace.navigate(Label.ABOUT) },
                    modifier = Modifier.semantics { contentDescription = description }) {
                    BadgedBox(badge = { if (newVersion != null) Badge() }) {
                        NavigationSymbol(Label.ABOUT)
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Box(Modifier.fillMaxWidth().animateContentSize(), contentAlignment = Alignment.Center) {
                    val bitmap = poster
                    if (bitmap != null && !imeOpen) {
                        Image(bitmap.asImageBitmap(), strings[Label.ARTWORK],
                            Modifier.fillMaxWidth().heightIn(max = 250.dp).aspectRatio(16f / 9)
                                .clip(MaterialTheme.shapes.extraLarge), contentScale = ContentScale.Crop)
                    } else if (!imeOpen && height > 380.dp) {
                        Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                            repeat(3) { i ->
                                Box(Modifier.size(88.dp).rotate(i * 30f)
                                    .background(colors.primaryContainer, RoundedCornerShape(28.dp)))
                            }
                            Icon(painterResource(R.drawable.levia_white), null, Modifier.size(62.dp),
                                tint = colors.onPrimaryContainer)
                        }
                    }
                }
                if (!imeOpen) panel.item?.title?.let { title ->
                    Text(title, Modifier.fillMaxWidth().padding(top = 12.dp), maxLines = 2,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                }
                if (!imeOpen) Spacer(Modifier.height(22.dp))
                OutlinedTextField(panel.text, workspace::input, Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge, minLines = 2, maxLines = 4,
                    label = { Text(strings[Label.LINK]) },
                    trailingIcon = {
                        TextButton({
                            if (panel.text.isNotEmpty()) workspace.input("") else {
                                val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                                val value = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
                                if (value != null) workspace.input(value.toString())
                            }
                        }) { Text(strings[if (panel.text.isEmpty()) Label.PASTE else Label.CLEAR]) }
                    })
                if (panel.loading) {
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                    Text(strings.stage(Stage.RESOLVING), style = MaterialTheme.typography.labelMedium)
                }
                panel.problem?.let { Text(strings.error(it), color = colors.error, modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(14.dp))
                Button(onClick = {
                    focus.clearFocus()
                    workspace.openDownload()
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                    enabled = panel.text.isNotBlank() && !panel.submitting, shapes = ButtonDefaults.shapes()) {
                    NavigationSymbol(Label.TASKS)
                    Spacer(Modifier.width(10.dp))
                    Text(strings[Label.DOWNLOAD], style = MaterialTheme.typography.titleMedium)
                }
                if (panel.requests.isNotEmpty() && !panel.loading) {
                    TextButton({
                        val header = "Levia ${androidLogVersion()} · ANDROID API ${android.os.Build.VERSION.SDK_INT} · report v4\n" +
                            "lookup ${panel.selection?.website} ${panel.problem ?: "OK"} preview_ms=${System.currentTimeMillis()}\n"
                        showLog(LogText(header + Diagnostics.requestReport(panel.requests, false),
                            header + Diagnostics.requestReport(panel.requests, true)))
                    }) { Text(strings[Label.EXPORT_LOG]) }
                }
            }
            Spacer(Modifier.height(68.dp))
        }
        val limit = minOf(LocalConfiguration.current.screenHeightDp.dp * .70f, (height - 60.dp).coerceAtLeast(68.dp))
        RecentSheet(Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            limit, workspace, strings, recent, panel.configuring, imeOpen, row)
    }
}

// The sheet and the area behind the floating tabs share one continuous background.
internal val ColorScheme.recentSheetColor
    get() = primaryContainer.copy(alpha = 0.48f).compositeOver(surface)

@Composable
private fun RecentSheet(
    modifier: Modifier, limit: androidx.compose.ui.unit.Dp, workspace: Workspace, strings: Strings,
    recent: List<TaskState>, configuring: Boolean, imeOpen: Boolean, row: @Composable (TaskState) -> Unit,
) {
    val peek = 68.dp
    val travel = with(LocalDensity.current) { (limit - peek).toPx().coerceAtLeast(1f) }
    // Only endpoints survive recreation. Drag progress belongs to the current gesture.
    var expanded by rememberSaveable { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (expanded) 1f else 0f) }
    val scope = rememberCoroutineScope()
    var motion by remember { mutableStateOf<Job?>(null) }
    val focus = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var pendingExpand by remember { mutableStateOf(false) }
    var imeDrag by remember { mutableFloatStateOf(0f) }
    fun settle(target: Float) {
        if (target == 1f && imeOpen) {
            pendingExpand = true
            focus.clearFocus()
            keyboard?.hide()
            return
        }
        motion?.cancel()
        expanded = target == 1f
        motion = scope.launch {
            animate(fraction, target, animationSpec = tween(260)) { value, _ -> fraction = value.coerceIn(0f, 1f) }
        }
    }
    LaunchedEffect(imeOpen) {
        imeDrag = 0f
        if (imeOpen) {
            motion?.cancel()
            expanded = false
            fraction = 0f
        } else if (pendingExpand) {
            pendingExpand = false
            if (!configuring) settle(1f)
        }
    }
    BackHandler(fraction > 0f && !configuring) { settle(0f) }

    fun finishDrag() {
        val threshold = 0.20f
        val open = when {
            imeOpen -> imeDrag >= threshold
            expanded -> fraction > 1f - threshold
            else -> fraction >= threshold
        }
        imeDrag = 0f
        settle(if (open) 1f else 0f)
    }

    // Only count movement consumed by the sheet, not scrolling within the list.
    fun move(delta: Float): Float {
        motion?.cancel()
        if (imeOpen) {
            imeDrag = (imeDrag - delta / travel).coerceIn(0f, 1f)
            return delta
        }
        val before = fraction
        fraction = (before - delta / travel).coerceIn(0f, 1f)
        return (before - fraction) * travel
    }
    val scroll = remember(travel, imeOpen) {
        object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (fraction == 1f && expanded) return Velocity.Zero
                finishDrag()
                return Velocity(0f, available.y)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && available.y < 0f)
                    Offset(0f, move(available.y)) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && available.y > 0f)
                    Offset(0f, move(available.y)) else Offset.Zero
        }
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.height(peek + (limit - peek) * (if (imeOpen) 0f else fraction)),
        color = colors.recentSheetColor, shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(Modifier.wrapContentWidth().widthIn(max = 640.dp).fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().height(peek)
                .draggable(rememberDraggableState { move(it) }, Orientation.Vertical,
                    onDragStopped = { finishDrag() })
                .semantics(mergeDescendants = true) {
                    if (fraction < 1f) expand { settle(1f); true }
                    if (fraction > 0f) collapse { settle(0f); true }
                }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(42.dp, 4.dp).background(colors.outline, MaterialTheme.shapes.small))
                Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(strings[Label.RECENT], Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    val atTop = expanded
                    val angle by animateFloatAsState(if (atTop) 180f else 0f, label = "recentArrow")
                    val action = strings[if (atTop) Label.COLLAPSE else Label.EXPAND]
                    IconButton(onClick = { settle(if (atTop) 0f else 1f) }, modifier = Modifier.size(48.dp)) {
                        Canvas(Modifier.size(24.dp).rotate(angle).semantics { contentDescription = action }) {
                            val peak = Offset(size.width / 2, size.height * .36f)
                            for (x in listOf(.24f, .76f)) drawLine(colors.onSurfaceVariant, peak,
                                Offset(size.width * x, size.height * .63f), 2.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
            }
            if (expanded || fraction > 0f) LazyColumn(Modifier.fillMaxSize().nestedScroll(scroll),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (recent.isEmpty()) item { Text(strings[Label.EMPTY]) }
                items(recent, key = { it.spec.id }) { row(it) }
                item { TextButton({ workspace.navigate(Label.HISTORY) }) { Text(strings[Label.HISTORY]) } }
            }
        }
    }
}
