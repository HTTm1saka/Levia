// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.leviamedia.core.*

data class Panel(
    val page: Label = Label.HOME,
    val text: String = "",
    val loading: Boolean = false,
    val selection: SourceLink? = null,
    val item: MediaItem? = null,
    val options: DownloadOptions = DownloadOptions(),
    val gifDraft: GifDraft? = null,
    val problem: FailureCode? = null,
    val requests: List<RequestTrace> = emptyList(),
    val offset: Int = 0,
    val selected: Map<Int, String> = emptyMap(),
    val overrides: Map<Int, DownloadOptions> = emptyMap(),
    val pending: List<SourceLink> = emptyList(),
    val poster: ByteArray? = null,
    val configuring: Boolean = false,
    val submitting: Boolean = false,
    val useDefaults: Boolean = false,
) {
    val visibleEntries get() = item?.let { if (it.album) it.entries else it.entries.take(50) }.orEmpty()
    val selectable by lazy {
        visibleEntries.mapIndexedNotNull { index, entry ->
            if (entry.available) (entry.position ?: offset + index + 1) to entry.id else null
        }.toMap()
    }
    val canToggle get() = !loading && !submitting && selectable.isNotEmpty()
    private val full get() = selectable.isNotEmpty() && selectable.all { selected[it.key] == it.value }
    val selectionLabel get() = if (item?.album == true) {
        if (full) Label.CLEAR_ALL else Label.SELECT_ALL
    } else if (full) Label.CLEAR_PAGE else Label.SELECT_PAGE

    fun toggleRange() = if (!canToggle) this else copy(
        selected = if (full) selected - selectable.keys else selected + selectable)

    val canConfirmEarly get() = configuring && loading && selection != null && selection.website != Website.DOUYIN &&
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
    initialAudio: String = "{}",
    private val saveAudio: (String) -> Unit = {},
    initialGif: String = "{}",
    private val saveGif: (String) -> Unit = {},
    private val saveSettings: (String) -> Unit = {},
) {
    private val presets = MutableStateFlow(kotlinx.serialization.json.Json.decodeFromString<Map<Website, SitePreset>>(initialPresets))
    val sites = presets.asStateFlow()

    fun preset(site: Website, value: SitePreset) {
        val next = presets.value + (site to value)
        savePresets(kotlinx.serialization.json.Json.encodeToString(next))
        presets.value = next
    }

    private fun presetFor(site: Website) = presets.value[site] ?: site.defaultPreset()

    private fun defaults(site: Website): DownloadOptions {
        val preset = presetFor(site)
        return preset.snapshot().copy(gif = gifSettings.value, useCookie = site == Website.BILIBILI && preset.useBiliCookie)
    }

    fun receive(value: String) {
        if (mutable.value.submitting) return
        resetInput(WebLinks.shareText(value))
        if (value.length > WebLinks.maxInput) return
        val site = WebLinks.parse(value).singleOrNull()?.website ?: return
        when (presetFor(site).action) {
            Reception.QUICK -> submit()
            Reception.DETAILS -> configure()
            Reception.ASK -> Unit
        }
    }

    private val gifSettings = MutableStateFlow(kotlinx.serialization.json.Json.decodeFromString<GifOptions>(initialGif))
    val gifDefaults = gifSettings.asStateFlow()

    fun setGif(value: GifOptions) {
        saveGif(kotlinx.serialization.json.Json.encodeToString(value))
        gifSettings.value = value
    }

    fun editGif(draft: GifDraft) {
        mutable.update { panel ->
            if (panel.submitting) panel else panel.copy(gifDraft = draft,
                options = panel.options.copy(gif = draft.value?.copy(keepSource = panel.options.gif.keepSource) ?: panel.options.gif))
        }
    }

    fun retryGif(state: TaskState, value: GifOptions) {
        scope.launch { queue.retry(state.spec.id, gif = value) }
    }

    private val audioSettings = MutableStateFlow(kotlinx.serialization.json.Json.decodeFromString<AudioSettings>(initialAudio))
    val audio = audioSettings.asStateFlow()

    fun setAudio(value: AudioSettings) {
        saveAudio(kotlinx.serialization.json.Json.encodeToString(value))
        audioSettings.value = value
    }

    private val saved = MutableStateFlow(EngineSettings.parse(initialSettings, legacy = true))
    init {
        if (initialSettings != saved.value.preview()) saveSettings(saved.value.preview())
    }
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
        if (mutable.value.submitting) return
        cancelPreview()
        mutable.update { Panel(page = page, text = it.text) }
    }

    fun input(value: String) {
        if (mutable.value.submitting) return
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
        if (links.size > 1 || panel.loading || panel.item != null || panel.selection?.website == Website.DOUYIN) {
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
            if (!panel.canToggle || panel.selectable[position] != id) return@update panel
            val selected = if (panel.selected[position] == id) panel.selected - position else panel.selected + (position to id)
            panel.copy(selected = selected)
        }
    }

    fun selectPage() = mutable.update { it.toggleRange() }

    fun configure(index: Int? = null, offset: Int = 0) {
        val current = panel.value
        resolve(index, offset, true, cookie = current.options.useCookie.takeIf { current.selection?.website == Website.BILIBILI })
    }

    fun biliIdentity(useCookie: Boolean) {
        val current = panel.value
        if (current.selection?.website != Website.BILIBILI || current.submitting) return
        resolve(current.options.mediaIndex, current.offset, true, cookie = useCookie)
    }

    fun retryDouyin(web: Boolean = panel.value.options.webParser, cookie: Boolean = panel.value.options.useCookie) =
        resolve(null, 0, true, web = web, cookie = cookie)

    fun albumOptions(position: Int, options: DownloadOptions) {
        mutable.update { if (it.submitting || position !in it.selectable) it
            else it.copy(overrides = it.overrides + (position to options)) }
    }

    private fun resolve(index: Int?, offset: Int, show: Boolean, debounce: Long = 0,
                        web: Boolean? = null, cookie: Boolean? = null, quick: Boolean = false) {
        if (mutable.value.submitting) return
        val source = mutable.value.selection ?: WebLinks.parse(mutable.value.text).singleOrNull()
            ?: return problem(FailureCode.INVALID_LINK)
        cancelPreview()
        val douyin = source.website == Website.DOUYIN
        val preset = defaults(source.website)
        val base = when {
            source.website != Website.BILIBILI || cookie == null -> preset
            cookie && !mutable.value.options.useCookie -> mutable.value.options.withQuality(Quality.BEST)
                .copy(mediaId = null, subtitle = null)
            cookie == mutable.value.options.useCookie -> mutable.value.options.copy(mediaId = null, streams = emptyList(), subtitle = null)
            else -> preset
        }
        val options = base.copy(mediaIndex = index, webParser = web ?: douyin, useCookie = cookie ?: base.useCookie)
        mutable.update { it.copy(loading = true, useDefaults = false, offset = offset, selection = source, item = null, poster = null, configuring = show,
            gifDraft = null, options = options, problem = null, requests = emptyList()) }
        lookup = scope.launch {
            try {
                delay(debounce)
                val trace: ((RequestTrace) -> Unit)? = if (!queue.detailedLog.value) null else { row ->
                    if (isActive && queue.detailedLog.value) mutable.update {
                        it.copy(requests = Diagnostics.record(it.requests, row))
                    }
                }
                val session = if (!douyin && preconnect && offset == 0) queue.prepare(source, options, saved.value, trace) else null
                prepared = session
                val (media, cover) = session?.ready?.await() ?: (queue.details(source, index, offset, trace, options) { canonical ->
                    if (isActive && douyin) mutable.update { if (it.selection == source) it.copy(selection = canonical) else it }
                } to null)
                ensureActive()
                val confirmed = mutable.value.acceptsDefault(media) || quick && !media.album && media.entries.isEmpty()
                val canonical = if (douyin) media.canonical?.let(WebLinks::parseOne)?.takeIf { it.website == Website.DOUYIN }
                    ?: throw LeviaException(FailureCode.INVALID_LINK) else source
                mutable.update {
                    it.copy(loading = false, useDefaults = false, item = media, poster = cover, offset = offset,
                        selection = canonical,
                        selected = if (index == null && !douyin) it.selected.filter { (pos, id) ->
                            media.entries.none { entry -> entry.position == pos && (entry.id != id || !entry.available) }
                        } else emptyMap(),
                        options = it.options.copy(mediaIndex = index, mediaId = media.id))
                }
                if (confirmed) submit()
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                ensureActive()
                val failure = error as? LeviaException
                val code = failure?.code ?: FailureCode.UNAVAILABLE
                queue.recordLookup(source.website, code, failure?.detail,
                    options.webParser || (douyin && mutable.value.selection?.url?.contains("/note/") == true), mutable.value.requests)
                ensureActive()
                problem(code)
            }
        }
    }

    fun options(value: DownloadOptions) {
        mutable.update { if (it.submitting) it else it.copy(options = value) }
    }

    fun submit() {
        val current = mutable.value
        if (current.submitting || current.loading) return
        if (current.gifDraft != null && current.gifDraft.value == null &&
            current.item?.let { current.options.output(it) } == OutputFormat.GIF) return
        if ((current.item?.album == true || current.item?.entries?.isNotEmpty() == true) && current.selected.isEmpty()) return
        val links = when {
            current.selection != null -> listOf(current.selection)
            else -> WebLinks.parse(current.text)
        }
        if (links.isEmpty()) return problem(FailureCode.INVALID_LINK)
        if (current.item == null && links.any { it.website == Website.DOUYIN }) {
            if (current.selection != null && current.problem != null) {
                mutable.update { it.copy(configuring = true) }
                return
            }
            val next = links.first { it.website == Website.DOUYIN }
            mutable.update { it.copy(selection = next, pending = links - next) }
            resolve(null, 0, true, quick = true)
            return
        }
        if (!mutable.compareAndSet(current, current.copy(submitting = true))) return
        val session = prepared
        prepared = null
        val options = current.options
        val engine = saved.value
        val audioOptions = audio.value

        val batchGif = gifSettings.value
        scope.launch {
            try {
                if (current.selected.isNotEmpty() && current.selection != null) {
                    session?.abandon()
                    val album = current.item?.takeIf { it.album }
                    val entries = album?.entries?.associateBy { it.position }
                    val tasks = current.selected.toSortedMap().map { (index, id) ->
                        val selected = (current.overrides[index] ?: options).copy(mediaIndex = index,
                            mediaId = id.takeIf { it.isNotEmpty() }, engine = engine, audio = audioOptions)
                        if (album == null) selected else {
                            val entry = entries?.get(index)?.takeIf { it.id == id && it.available }
                                ?: throw LeviaException(FailureCode.SELECTION)
                            selected.copy(image = entry.type.kind == MediaKind.IMAGE,
                                albumDigits = maxOf(2, album.entries.size.toString().length)).pin(entry)
                        }
                    }
                    queue.submitBatch(tasks.map { current.selection to it }, album = album != null)
                } else {
                    val tasks = links.map { link ->
                        val chosen = when {
                            current.selection == null -> defaults(link.website).copy(gif = batchGif)
                            link.website == Website.DOUYIN -> options.pin(requireNotNull(current.item))
                            else -> options
                        }
                        link to chosen.copy(engine = engine, audio = audioOptions)
                    }
                    if (tasks.size == 1) {
                        val (link, chosen) = tasks.single()
                        queue.submit(link, chosen, session, current.requests)
                    } else {
                        session?.abandon()
                        queue.submitBatch(tasks)
                    }
                }
                if (current.pending.isEmpty()) mutable.value = Panel(page = Label.TASKS)
                else {
                    mutable.value = Panel(text = current.pending.joinToString("\n") { it.url })
                    submit()
                }
            } catch (error: Exception) {
                session?.abandon()
                if (error is CancellationException) throw error
                mutable.update { it.copy(submitting = false) }
                problem((error as? LeviaException)?.code ?: FailureCode.STORAGE)
            }
        }
    }

    private val checks = MutableStateFlow<Map<String, Label>>(emptyMap())
    val fileChecks = checks.asStateFlow()

    fun redownload(state: TaskState, format: OutputFormat, quality: Quality) {
        scope.launch { queue.retry(state.spec.id, replacement = format, quality = quality) }
    }

    fun perform(state: TaskState, action: Label) {
        scope.launch {
            val id = state.spec.id
            when (action) {
                Label.CONFIRM_MIXED -> queue.retry(id, confirmMixed = true)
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

private fun DownloadOptions.pin(media: MediaItem): DownloadOptions {
    if (image) return this
    val ids = media.select(copy(allowMixed = true)).map { it.id }
    return copy(streams = ids)
}

val TaskState.retired get() = spec.source.website == Website.LOCAL ||
    spec.options.format?.retired == true || checkpoint?.format?.retired == true

val TaskState.canReselect get() = !spec.options.image && spec.source.website != Website.LOCAL &&
    stage in setOf(Stage.FAILED, Stage.PAUSED, Stage.CANCELED) &&
    (retired || failure in setOf(FailureCode.INCOMPATIBLE, FailureCode.SELECTION, FailureCode.UNSUPPORTED, FailureCode.SUBTITLE))

fun TaskState.actions(): List<Label> = when {
    retired && stage == Stage.CANCELED -> listOf(Label.REMOVE)
    retired && stage != Stage.COMPLETED -> listOf(Label.CANCEL)
    stage == Stage.PAUSED && failure == FailureCode.MIXED_AUDIO -> listOf(Label.CONFIRM_MIXED, Label.CANCEL)
    else -> when (stage) {
        Stage.COMPLETED -> listOf(Label.OPEN, Label.CHECK, Label.REMOVE)
        Stage.CANCELED -> listOf(Label.RETRY, Label.REMOVE)
        Stage.FAILED -> listOf(Label.RETRY, Label.CANCEL)
        Stage.PAUSED -> listOf(Label.RESUME, Label.CANCEL)
        Stage.FINALIZING, Stage.CANCELING, Stage.PAUSING -> emptyList()
        else -> listOf(Label.PAUSE, Label.CANCEL)
    }
}

fun List<TaskState>.forPage(page: Label) = when (page) {
    Label.HOME -> take(5)
    Label.HISTORY -> filter { it.stage == Stage.COMPLETED || it.stage == Stage.CANCELED }
    Label.TASKS -> filterNot { it.stage == Stage.COMPLETED || it.stage == Stage.CANCELED }
    else -> emptyList()
}
