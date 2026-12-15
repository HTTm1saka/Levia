// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.ravenmedia.core.*

data class Panel(
    val page: Label = Label.HOME,
    val text: String = "",
    val loading: Boolean = false,
    val selection: SourceLink? = null,
    val item: MediaItem? = null,
    val options: DownloadOptions = DownloadOptions(),
    val problem: FailureCode? = null,
    val requests: List<RequestTrace> = emptyList(),
    val encoders: List<AvcEncoder> = emptyList(),
    val offset: Int = 0,
    val selected: Map<Int, String> = emptyMap(),
    val poster: ByteArray? = null,
    val configuring: Boolean = false,
    val submitting: Boolean = false,
    val useDefaults: Boolean = false,
) {
    val canConfirmEarly get() = configuring && loading && selection != null &&
        options.mediaIndex == null && offset == 0 && selected.isEmpty() && !submitting && problem == null

    fun acceptsDefault(media: MediaItem) = canConfirmEarly && useDefaults &&
        media.entries.isEmpty() && media.type.kind != MediaKind.UNKNOWN && media.streams.isNotEmpty()
}

class Workspace(
    private val scope: CoroutineScope,
    val queue: TaskQueue,
    initialSettings: String = "",
    initialPresets: String = "{}",
    private val preconnect: Boolean = false,
    private val savePresets: (String) -> Unit = {},
    private val saveSettings: (String) -> Unit = {},
) {
    private val presets = MutableStateFlow(kotlinx.serialization.json.Json.decodeFromString<Map<Website, SitePreset>>(initialPresets))
    val sites = presets.asStateFlow()

    fun preset(site: Website, value: SitePreset) {
        val next = presets.value + (site to value)
        savePresets(kotlinx.serialization.json.Json.encodeToString(next))
        presets.value = next
    }

    private fun presetFor(site: Website) = presets.value[site] ?: SitePreset()

    fun receive(value: String) {
        resetInput(WebLinks.shareText(value))
        if (value.length > WebLinks.maxInput) return
        val site = WebLinks.parse(value).singleOrNull()?.website ?: return
        when (presetFor(site).action) {
            Reception.QUICK -> submit()
            Reception.DETAILS -> configure()
            Reception.ASK -> Unit
        }
    }

    private val saved = MutableStateFlow(EngineSettings.parse(initialSettings))
    val settings = saved.asStateFlow()

    fun applyOptions(raw: String): Boolean {
        val settings = try {
            EngineSettings.parse(raw)
        } catch (_: IllegalArgumentException) {
            return false
        }
        saveSettings(settings.preview())
        saved.value = settings
        return true
    }
    private val mutable = MutableStateFlow(Panel())
    val panel = mutable.asStateFlow()
    private var lookup: Job? = null
    private var prepared: PreparedDownload? = null

    fun cancelPreview() {
        lookup?.cancel()
        prepared?.abandon()
        prepared = null
    }

    fun navigate(page: Label) {
        cancelPreview()
        mutable.update { Panel(page = page, text = it.text) }
    }

    fun input(value: String) {
        if (value.length > WebLinks.maxInput) return problem(FailureCode.INVALID_LINK)
        val old = mutable.value.text
        val pasted = value.length > old.length + 1 || (value.startsWith("http") && !value.startsWith(old) && value.length > 10)
        val text = if (pasted) WebLinks.shareText(value) else value
        if (old == text && mutable.value.problem == null) return
        resetInput(text)
        if (preconnect && WebLinks.parse(text).size == 1) resolve(null, 0, false, if (pasted) 0L else 550L)
    }

    private fun resetInput(text: String) {
        cancelPreview()
        mutable.update { Panel(page = it.page, text = text) }
    }

    fun openDownload() {
        val panel = mutable.value
        val links = WebLinks.parse(panel.text)
        if (links.isEmpty()) return problem(FailureCode.INVALID_LINK)
        if (links.size > 1 || panel.loading || panel.item != null) {
            mutable.update { it.copy(configuring = true) }
        } else configure()
    }

    fun closeDownload() {
        mutable.update { it.copy(configuring = false, useDefaults = false) }
    }

    fun confirmDefaults(enabled: Boolean) {
        mutable.update { it.copy(useDefaults = enabled && it.canConfirmEarly) }
    }

    fun problem(code: FailureCode) = mutable.update { it.copy(problem = code, loading = false, useDefaults = false) }

    fun toggleEntry(position: Int, id: String) {
        mutable.update { panel ->
            val selected = if (position in panel.selected) panel.selected - position else panel.selected + (position to id)
            panel.copy(selected = selected)
        }
    }

    fun selectPage() {
        mutable.update { panel ->
            val entries = panel.item?.entries.orEmpty().take(50).mapIndexed { index, item ->
                (item.position ?: panel.offset + index + 1) to item.id
            }
            panel.copy(selected = panel.selected + entries)
        }
    }

    fun configure(index: Int? = null, offset: Int = 0) = resolve(index, offset, true)

    private fun resolve(index: Int?, offset: Int, show: Boolean, debounce: Long = 0) {
        val source = mutable.value.selection ?: WebLinks.parse(mutable.value.text).singleOrNull()
            ?: return problem(FailureCode.INVALID_LINK)
        cancelPreview()
        mutable.update { it.copy(loading = true, useDefaults = false, offset = offset, selection = source, item = null, poster = null, configuring = show,
            options = presetFor(source.website).snapshot().copy(mediaIndex = index), problem = null, requests = emptyList()) }
        lookup = scope.launch {
            try {
                delay(debounce)
                val trace: ((RequestTrace) -> Unit)? = if (!queue.detailedLog.value) null else { row ->
                    if (isActive && queue.detailedLog.value) mutable.update {
                        it.copy(requests = Diagnostics.record(it.requests, row))
                    }
                }
                val session = if (preconnect && offset == 0) queue.prepare(source, index, saved.value, trace) else null
                prepared = session
                val (media, cover) = session?.ready?.await() ?: (queue.details(source, index, offset, trace) to null)
                ensureActive()
                val confirmed = mutable.value.acceptsDefault(media)
                mutable.update {
                    it.copy(loading = false, useDefaults = false, item = media, poster = cover, offset = offset,
                        selected = if (index == null) it.selected else emptyMap(),
                        options = it.options.copy(mediaIndex = index, mediaId = media.id))
                }
                if (confirmed) submit()
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                ensureActive()
                problem((error as? RavenException)?.code ?: FailureCode.UNAVAILABLE)
            }
        }
    }

    fun options(value: DownloadOptions) {
        mutable.update { it.copy(options = value) }
        if (value.format in setOf(OutputFormat.MP4, OutputFormat.MKV) && mutable.value.encoders.isEmpty()) {
            scope.launch {
                try {
                    val available = queue.encoders()
                    mutable.update { it.copy(encoders = available) }
                } catch (failure: RavenException) {
                    problem(failure.code)
                }
            }
        }
    }

    fun submit(local: String? = null) {
        val current = mutable.value
        if (current.submitting) return
        val links = when {
            local != null -> listOf(SourceLink(local, Website.LOCAL))
            current.selection != null -> listOf(current.selection)
            else -> WebLinks.parse(current.text)
        }
        if (links.isEmpty()) return problem(FailureCode.INVALID_LINK)
        val session = prepared
        prepared = null
        mutable.update { it.copy(submitting = true) }
        val options = if (local != null) current.options.copy(format = current.options.format ?: OutputFormat.GIF) else current.options
        scope.launch {
            try {
                if (current.selected.isNotEmpty() && current.selection != null && local == null) {
                    session?.abandon()
                    for ((index, id) in current.selected.toSortedMap()) {
                        val selected = options.copy(mediaIndex = index, mediaId = id.takeIf { it.isNotEmpty() }, engine = saved.value)
                        queue.submit(current.selection, selected)
                    }
                } else {
                    for (link in links) {
                        val chosen = if (current.selection == null && local == null) presetFor(link.website).snapshot() else options
                        queue.submit(link, chosen.copy(engine = saved.value), session, current.requests)
                    }
                }
                mutable.value = Panel(page = Label.TASKS)
            } catch (error: Exception) {
                session?.abandon()
                if (error is CancellationException) throw error
                mutable.update { it.copy(submitting = false) }
                problem(FailureCode.STORAGE)
            }
        }
    }

    private val checks = MutableStateFlow<Map<String, Label>>(emptyMap())
    val fileChecks = checks.asStateFlow()

    fun perform(state: TaskState, action: Label) {
        scope.launch {
            val id = state.spec.id
            when (action) {
                Label.PAUSE -> queue.stop(id, false)
                Label.CANCEL -> queue.stop(id, true)
                Label.LOG_TRACE_RETRY -> queue.retry(id, traceOnce = true)
                Label.RETRY, Label.RESUME -> queue.retry(id)
                Label.CHECK -> {
                    if (checks.value[id] == Label.CHECKING) return@launch
                    checks.update { it + (id to Label.CHECKING) }
                    val result = queue.verify(state)
                    checks.update { it + (id to result.label) }
                }
                Label.REMOVE -> {
                    queue.forget(id)
                    checks.update { it - id }
                }
                else -> error("Unsupported queue action")
            }
        }
    }
}

fun TaskState.actions(): List<Label> = when (stage) {
    Stage.COMPLETED -> listOf(Label.OPEN, Label.CHECK, Label.REMOVE)
    Stage.CANCELED -> listOf(Label.RETRY, Label.REMOVE)
    Stage.FAILED -> listOf(Label.RETRY, Label.CANCEL)
    Stage.PAUSED -> listOf(Label.RESUME, Label.CANCEL)
    Stage.FINALIZING, Stage.CANCELING, Stage.PAUSING -> emptyList()
    else -> listOf(Label.PAUSE, Label.CANCEL)
}

fun List<TaskState>.forPage(page: Label) = when (page) {
    Label.HOME -> take(5)
    Label.HISTORY -> filter { it.stage == Stage.COMPLETED || it.stage == Stage.CANCELED }
    Label.TASKS -> filterNot { it.stage == Stage.COMPLETED || it.stage == Stage.CANCELED }
    else -> emptyList()
}
