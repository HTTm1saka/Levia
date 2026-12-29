// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import java.io.Closeable
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import org.leviamedia.core.*
import kotlin.coroutines.coroutineContext

// Retired encoder/GIF fields may be present in encrypted or prototype task JSON.
internal val taskJson = Json { ignoreUnknownKeys = true }

interface TaskTable : Closeable {
    fun load(): List<String>
    fun save(id: String, data: String)
    /** Write in iteration order. A failed batch must leave all rows unchanged. */
    fun saveAll(records: Map<String, String>)
    fun remove(id: String)
}

class TaskQueue(
    private val table: TaskTable,
    private val pipeline: Pipeline,
    downloads: Int,
    private val clock: TaskClock = DeviceClock(),
    private val appBuild: String? = null,
    private val lookupLog: LookupLog? = null,
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val updates by lazy { Updates(scope, pipeline.engines) }
    private val slots = Semaphore(downloads)
    private val jobs = mutableMapOf<String, Job>()
    private val mutable = MutableStateFlow<List<TaskState>>(emptyList())
    // Per-process opt-in. No stored credentials, raw URLs or network traces by default.
    val detailedLog = MutableStateFlow(false)
    val states: StateFlow<List<TaskState>> = mutable.asStateFlow()

    init {
        val now = clock.now().instantMillis
        lookupLog?.restore(now)
        val changed = mutableListOf<TaskState>()
        val rows = table.load().map {
            val loaded = taskJson.decodeFromString<TaskState>(it)
            val options = loaded.spec.options
            val settings = EngineSettings.parse(options.engine.preview())
            val old = loaded.copy(requests = Diagnostics.recentRequests(loaded.requests, now),
                spec = loaded.spec.copy(options = options.copy(engine = settings)))
            val restored = if (old.retired && old.stage !in setOf(Stage.COMPLETED, Stage.CANCELED)) {
                old.copy(stage = Stage.PAUSED, failure = FailureCode.REMOVED, progress = null)
            } else if (!old.stage.isActive) old.copy(events = Diagnostics.recent(old.events, now)) else {
                Diagnostics.append(old.copy(stage = Stage.PAUSED, failure = FailureCode.INTERRUPTED, progress = null,
                    revision = old.revision + 1), now, appBuild = appBuild)
            }
            if (loaded != restored) changed.add(restored)
            restored
        }
        persist(changed)
        mutable.value = rows
    }

    private fun persist(rows: List<TaskState>) {
        when (rows.size) {
            0 -> return
            1 -> table.save(rows.first().spec.id, Json.encodeToString(rows.first()))
            else -> table.saveAll(rows.associate { it.spec.id to Json.encodeToString(it) })
        }
    }

    internal fun prepare(link: SourceLink, options: DownloadOptions, settings: EngineSettings, trace: ((RequestTrace) -> Unit)?) =
        pipeline.prepare(scope, link, options, settings, trace)

    fun cookies(site: Website) = pipeline.cookies(site)
    suspend fun thumbnail(url: String) = pipeline.thumbnail(url)

    suspend fun cover(task: TaskSpec) = withContext(Dispatchers.IO) { pipeline.cover(task) }

    suspend fun submit(link: SourceLink, options: DownloadOptions = DownloadOptions(),
                       prepared: PreparedDownload? = null, previewRequests: List<RequestTrace> = emptyList(),
                       created: TaskCreation? = null): String {
        val session = prepared?.takeIf { it.claim(link, options) }
        if (session == null) prepared?.abandon()
        val task = TaskSpec(session?.id ?: UUID.randomUUID().toString(), link, created ?: clock.now(), options)
        try {
            withContext(Dispatchers.IO) { enqueue(listOf(task), session, previewRequests) }
        } catch (error: Exception) {
            if (session != null && states.value.none { it.spec.id == task.id }) {
                session.stop()
                pipeline.cleanup(task)
            }
            throw error
        }
        return task.id
    }

    internal suspend fun submitBatch(items: List<Pair<SourceLink, DownloadOptions>>, album: Boolean = false) = withContext(Dispatchers.IO) {
        require(items.isNotEmpty())
        val created = if (album) clock.now() else null
        created?.let { pipeline.reserveAlbum(it.localFileBase) }.use { reservation ->
            val tasks = items.map { (link, options) ->
                TaskSpec(UUID.randomUUID().toString(), link, created ?: clock.now(),
                    options.copy(albumDirectory = reservation?.name))
            }
            ensureActive()
            enqueue(tasks, reservation = reservation)
        }
    }

    private fun enqueue(tasks: List<TaskSpec>, session: PreparedDownload? = null,
                        previewRequests: List<RequestTrace> = emptyList(), reservation: AlbumReservation? = null) {
        synchronized(this) {
            val requests = if (session != null && detailedLog.value) previewRequests else emptyList()
            val rows = tasks.map { task ->
                Diagnostics.append(TaskState(task, requests = requests), task.created.instantMillis, appBuild = appBuild)
            }
            // Commit in selection order, then mirror load()'s newest-first ordering in one emission.
            persist(rows)
            reservation?.commit()
            mutable.value = rows.asReversed() + mutable.value
            for (task in tasks) launchTask(task, prepared = session)
        }
    }

    val lookupFailures get() = lookupLog?.entries.orEmpty()

    internal suspend fun recordLookup(site: Website, error: FailureCode, detail: NetworkDetail?,
                                      webParser: Boolean, requests: List<RequestTrace>) {
        val log = lookupLog ?: return
        val event = LookupFailure(clock.now().instantMillis, site, error, detail, webParser, appBuild,
            if (detailedLog.value) requests else emptyList())
        withContext(Dispatchers.IO) { log.record(event) }
    }

    suspend fun clearEvents() = withContext(Dispatchers.IO) {
        synchronized(this@TaskQueue) {
            lookupLog?.clear()
            val changed = mutableListOf<TaskState>()
            val rows = mutable.value.map { state ->
                if (state.events.isEmpty() && state.requests.isEmpty()) state
                else state.copy(events = emptyList(), requests = emptyList(), revision = state.revision + 1)
                    .also { changed.add(it) }
            }
            persist(changed)
            if (changed.isNotEmpty()) mutable.value = rows
        }
    }

    suspend fun verify(state: TaskState) = pipeline.verify(state.artifacts + state.previousArtifacts)


    suspend fun details(link: SourceLink, index: Int? = null, offset: Int = 0, trace: ((RequestTrace) -> Unit)? = null, options: DownloadOptions = DownloadOptions(),
                        canonical: ((SourceLink) -> Unit)? = null) =
        pipeline.preview(link, index, offset = offset, trace = trace, options = options, canonical = canonical)

    private fun launchTask(task: TaskSpec, traceOnce: Boolean = false, prepared: PreparedDownload? = null) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                slots.withPermit {
                    val state = mutable.value.first { it.spec.id == task.id }
                    val trace: ((RequestTrace) -> Unit)? = if (!traceOnce && !detailedLog.value) null else { row ->
                        if (traceOnce || detailedLog.value) update(task.id) {
                            it.copy(requests = Diagnostics.recentRequests(Diagnostics.record(it.requests, row.copy(attempt = it.attempt)),
                                clock.now().instantMillis))
                        }
                    }
                    val result = pipeline.run(task, state.checkpoint, state.artifacts, { files ->
                        update(task.id) { it.copy(artifacts = files) }
                    }, ::updateStage, trace, prepared) { saved ->
                        update(task.id) { it.copy(checkpoint = saved) }
                    }
                    update(task.id) { it.copy(stage = Stage.COMPLETED, artifacts = result, checkpoint = null, progress = null) }
                    // A locked temporary file must never change an already committed download to FAILED.
                    try {
                        pipeline.cleanup(task)
                    } catch (_: java.io.IOException) {
                        update(task.id) { it.copy(failure = FailureCode.CLEANUP) }
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                update(task.id, (error as? LeviaException)?.detail) {
                    val failure = (error as? LeviaException)?.code ?: when (error) {
                        is java.io.IOException -> FailureCode.STORAGE
                        else -> FailureCode.PROCESS
                    }
                    it.copy(stage = if (failure == FailureCode.MIXED_AUDIO) Stage.PAUSED else Stage.FAILED,
                        failure = failure, progress = null)
                }
            } finally {
                prepared?.stop()
                synchronized(this@TaskQueue) { if (jobs[task.id] == coroutineContext[Job]) jobs.remove(task.id) }
            }
        }
        jobs[task.id] = job
        job.start()
    }

    private fun updateStage(id: String, stage: Stage, progress: Progress?) {
        update(id, transientProgress = progress != null) { state ->
            if (state.stage == Stage.CANCELING || state.stage == Stage.PAUSING) throw CancellationException()
            state.copy(stage = stage, progress = progress, gifReport = progress?.gif ?: state.gifReport)
        }
    }

    @Synchronized
    private fun update(id: String, detail: NetworkDetail? = null, transientProgress: Boolean = false, change: (TaskState) -> TaskState) {
        val current = mutable.value
        val position = current.indexOfFirst { it.spec.id == id }
        if (position < 0) return
        val old = current[position]
        val changed = change(old).copy(revision = old.revision + 1)
        val next = if (old.stage != changed.stage || old.failure != changed.failure) {
            Diagnostics.append(changed, clock.now().instantMillis, old.stage, detail, appBuild)
        } else changed
        // Live byte counters are never a resume checkpoint. Persist every stage and genuine checkpoint.
        if (!transientProgress || old.stage != next.stage || old.failure != next.failure) {
            table.save(id, Json.encodeToString(next))
        }
        mutable.value = current.toMutableList().also { it[position] = next }
    }

    suspend fun stop(id: String, cancel: Boolean) = withContext(Dispatchers.IO) {
        val job = synchronized(this@TaskQueue) {
            val state = mutable.value.find { it.spec.id == id } ?: return@withContext
            if (state.stage == Stage.FINALIZING || state.stage == Stage.COMPLETED ||
                state.stage == Stage.CANCELED || state.stage == Stage.CANCELING || state.stage == Stage.PAUSING
            ) return@withContext
            update(id) { it.copy(stage = if (cancel) Stage.CANCELING else Stage.PAUSING) }
            jobs[id]
        }
        job?.cancelAndJoin()
        synchronized(this@TaskQueue) {
            jobs.remove(id)
            update(id) {
                if (cancel) {
                    try {
                        pipeline.cleanup(it.spec)
                    } catch (_: java.io.IOException) {
                        return@update it.copy(stage = Stage.FAILED, failure = FailureCode.CLEANUP, progress = null)
                    }
                }
                it.copy(stage = if (cancel) Stage.CANCELED else Stage.PAUSED, progress = null,
                    checkpoint = if (cancel) null else it.checkpoint)
            }
        }
    }

    suspend fun retry(id: String, traceOnce: Boolean = false,
                      confirmMixed: Boolean = false, replacement: OutputFormat? = null, quality: Quality? = null,
                      gif: GifOptions? = null) = withContext(Dispatchers.IO) {
        synchronized(this@TaskQueue) {
            val task = mutable.value.find { it.spec.id == id } ?: return@withContext
            if (task.stage !in setOf(Stage.FAILED, Stage.PAUSED, Stage.CANCELED) || jobs.containsKey(id)) return@withContext
            // Older builds stored bili2233.cn tasks as OTHER. Reclassify only unacquired Bili inputs.
            val link = task.spec.source
            val revised = if (task.checkpoint == null && link.website in setOf(Website.OTHER, Website.BILIBILI))
                WebLinks.parse(link.url).singleOrNull()?.takeIf { it.website == Website.BILIBILI } else null
            if (link.website == Website.LOCAL || task.retired && replacement == null) return@withContext
            val options = when {
                gif != null -> {
                    if (task.failure != FailureCode.GIF_LIMIT || task.artifacts.isNotEmpty()) return@withContext
                    task.spec.options.copy(gif = gif)
                }
                replacement != null -> {
                    if (replacement !in outputs) return@withContext
                    // Preserve the old workspace until the user has explicitly requested another download.
                    try {
                        pipeline.cleanup(task.spec)
                    } catch (_: java.io.IOException) {
                        update(id) { it.copy(failure = FailureCode.CLEANUP) }
                        return@withContext
                    }
                    task.spec.options.withFormat(replacement).let {
                        if (quality != null && !replacement.audioOnly) it.copy(quality = quality) else it
                    }.copy(allowMixed = false, subtitle = null)
                }
                task.failure == FailureCode.MIXED_AUDIO -> {
                    if (!confirmMixed) return@withContext
                    task.spec.options.copy(allowMixed = true)
                }
                else -> task.spec.options
            }
            val spec = task.spec.copy(source = revised ?: link, options = options)
            update(id) { state ->
                val history = if (spec.source.website == link.website) state.events else state.events.map {
                    if (it.site == null) it.copy(site = link.website) else it
                }
                state.copy(spec = spec, events = history, gifReport = null,
                    checkpoint = state.checkpoint.takeIf { replacement == null },
                    previousArtifacts = if (replacement == null) state.previousArtifacts else state.previousArtifacts + state.artifacts,
                    artifacts = if (replacement == null) state.artifacts else emptyList(),
                    stage = Stage.QUEUED, failure = null, attempt = state.attempt + 1)
            }
            launchTask(spec, traceOnce)
        }
    }

    suspend fun forget(id: String) = withContext(Dispatchers.IO) {
        synchronized(this@TaskQueue) {
            val state = mutable.value.find { it.spec.id == id } ?: return@withContext
            if (state.stage !in setOf(Stage.COMPLETED, Stage.CANCELED)) return@withContext
            pipeline.cleanup(state.spec)
            pipeline.forgetCover(state.spec)
            table.remove(id)
            mutable.value = mutable.value.filterNot { it.spec.id == id }
        }
    }

    override fun close() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        table.close()
    }
}
