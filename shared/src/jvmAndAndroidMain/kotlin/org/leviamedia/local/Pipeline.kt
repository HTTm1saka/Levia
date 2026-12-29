// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.leviamedia.core.*

suspend fun java.io.InputStream.sha256(): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(128 * 1024)
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = read(buffer)
        if (count == -1) break
        digest.update(buffer, 0, count)
    }
    return digest.digest().toHexString()
}

enum class FileCheck(val label: Label) {
    MISSING(Label.MISSING), CHANGED(Label.CHANGED), SIZE_ONLY(Label.SIZE_ONLY), VERIFIED(Label.VERIFIED)
}

interface Publisher {
    fun forTask(task: TaskSpec): Publisher = this
    fun reserveAlbum(date: String): AlbumReservation = throw LeviaException(FailureCode.STORAGE)

    fun open(artifact: Artifact): java.io.InputStream

    suspend fun inspect(artifact: Artifact): FileCheck = withContext(Dispatchers.IO) {
        try {
            open(artifact).use { input ->
                if (artifact.sha256 != null) {
                    if (input.sha256() == artifact.sha256) FileCheck.VERIFIED else FileCheck.CHANGED
                } else {
                    var size = 0L
                    val buffer = ByteArray(65536)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count == -1) break
                        size += count
                    }
                    if (size == artifact.bytes) FileCheck.SIZE_ONLY else FileCheck.CHANGED
                }
            }
        } catch (canceled: CancellationException) {
            throw canceled
        } catch (_: Exception) {
            FileCheck.MISSING
        }
    }

    suspend fun publish(file: Path, base: String, extension: String): Artifact
}

class Pipeline(
    private val directory: Path,
    components: LocalComponents,
    private val publisher: Publisher,
    vararg stores: SiteCookies,
) {
    internal val engines = EngineStore(directory.resolveSibling("yt-dlp-updates"), components)
    private val components get() = engines.active
    private val stores = stores.associateBy { it.site }
    fun cookies(site: Website) = stores[site]
    fun reserveAlbum(date: String) = publisher.reserveAlbum(date)

    suspend fun thumbnail(url: String) = withContext(Dispatchers.IO) {
        resolving.withPermit {
            val temp = Files.createTempDirectory(directory, "thumb")
            try { YtDlp(components).thumbnail(url, temp) } finally { Files.deleteIfExists(temp) }
        }
    }

    private val processing = Semaphore(1)
    private val resolving = Semaphore(2)

    internal fun prepare(scope: CoroutineScope, link: SourceLink, options: DownloadOptions, settings: EngineSettings,
                         trace: ((RequestTrace) -> Unit)?) =
        PreparedDownload(scope, directory, components, link, options, settings, trace, cookies(link.website))

    private fun coverPath(task: TaskSpec) = directory.resolve("${task.id}.cover")
    internal fun cover(task: TaskSpec): ByteArray? = runCatching {
        val path = coverPath(task)
        if (Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) in 1..2_097_152L)
            Files.readAllBytes(path) else null
    }.getOrNull()
    internal fun forgetCover(task: TaskSpec) { Files.deleteIfExists(coverPath(task)) }

    suspend fun verify(files: List<Artifact>): FileCheck =
        files.map { publisher.inspect(it) }.minByOrNull { it.ordinal } ?: FileCheck.MISSING

    suspend fun preview(link: SourceLink, index: Int? = null, engine: YtDlp? = null, offset: Int = 0,
                        trace: ((RequestTrace) -> Unit)? = null, options: DownloadOptions = DownloadOptions(),
                        canonical: ((SourceLink) -> Unit)? = null): MediaItem = withContext(Dispatchers.IO) {
        resolving.withPermit {
            val work = Files.createTempDirectory(directory, "lookup")
            try {
                val extractor = engine ?: YtDlp(components, trace = trace).also {
                    it.onCanonical = canonical
                    it.options = options
                    it.cookies = cookies(link.website)
                }
                extractor.resolve(link, work, index, offset)
            } finally {
                work.toFile().deleteRecursively()
            }
        }
    }

    private suspend fun fingerprint(workspace: Path, file: Path): CachedStream {
        if (!Files.isDirectory(file.parent, NOFOLLOW_LINKS) || !Files.isRegularFile(file, NOFOLLOW_LINKS) ||
            !file.toRealPath().startsWith(workspace.toRealPath()) || Files.size(file) == 0L
        ) throw LeviaException(FailureCode.VERIFICATION)
        val hash = Files.newInputStream(file).use { it.sha256() }
        return CachedStream(workspace.relativize(file).toString().replace('\\', '/'), Files.size(file),
            hash)
    }

    private suspend fun acquire(
        task: TaskSpec, workspace: Path, stage: (String, Stage, Progress?) -> Unit, trace: ((RequestTrace) -> Unit)?,
        prepared: PreparedDownload?,
    ): SourceCheckpoint {
        val engine = YtDlp(components, task.options.engine, trace).also {
            it.options = task.options
            it.cookies = cookies(task.source.website)
        }
        if (task.source.website == Website.LOCAL) throw LeviaException(FailureCode.REMOVED)
        stage(task.id, Stage.RESOLVING, null)
        if (WebLinks.parseOne(task.source.url) != task.source) throw LeviaException(FailureCode.INVALID_LINK)
        lateinit var item: MediaItem
        lateinit var selected: List<MediaStream>
        lateinit var base: String
        var last = 0L
        fun choose(value: MediaItem): List<MediaStream> {
            if (value.entries.isNotEmpty()) throw LeviaException(FailureCode.SELECTION)
            item = value
            selected = item.select(task.options)
            base = NameTemplate.render(task, item, selected.firstOrNull())
            val poster = workspace.resolve("poster.img")
            if (Files.isRegularFile(poster, NOFOLLOW_LINKS)) runCatching {
                Files.move(poster, coverPath(task), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
            stage(task.id, Stage.READY, null)
            return selected
        }
        fun progress(value: Progress) {
            val now = System.nanoTime()
            if (now - last > 150_000_000L) {
                stage(task.id, Stage.DOWNLOADING, value)
                last = now
            }
        }
        val inputs = if (task.source.website == Website.DOUYIN || task.options.useCookie || components.onePass || task.options.subtitle != null) {
            resolving.acquire()
            var resolvingHeld = true
            try {
                val selection: (MediaItem) -> List<MediaStream> = { value ->
                    val formats = choose(value)
                    stage(task.id, Stage.DOWNLOADING, null)
                    resolvingHeld = false
                    resolving.release()
                    formats
                }
                prepared?.transfer(selection, ::progress, trace)
                    ?: engine.acquire(task.source, workspace, task.options.mediaIndex, selection, subtitle = { task.options.subtitle }, progress = ::progress)
            } finally {
                if (resolvingHeld) resolving.release()
            }
        } else {
            choose(preview(task.source, task.options.mediaIndex, engine))
            selected.mapIndexed { index, stream ->
                stage(task.id, Stage.DOWNLOADING, null)
                val target = workspace.resolve("stream-$index-${stream.id}")
                engine.download(task.source, target, stream, task.options.mediaIndex, item.id, ::progress)
            }
        }
        val subtitle = task.options.subtitle?.let { fingerprint(workspace, workspace.resolve("subtitle.${it.ext}")) }
        return SourceCheckpoint(inputs.map { fingerprint(workspace, it) }, base, task.options.output(item), subtitle = subtitle)
    }

    suspend fun run(
        task: TaskSpec,
        checkpoint: SourceCheckpoint?,
        published: List<Artifact>,
        record: (List<Artifact>) -> Unit,
        stage: (String, Stage, Progress?) -> Unit,
        trace: ((RequestTrace) -> Unit)? = null,
        prepared: PreparedDownload? = null,
        save: (SourceCheckpoint?) -> Unit,
    ): List<Artifact> {
        val processor = Ffmpeg(components)
        val fresh = task.source.website == Website.DOUYIN
        val refresh = fresh && checkpoint?.format != OutputFormat.GIF
        if (refresh) {
            cleanup(task)
            if (checkpoint != null) save(null)
        }
        val workspace = Files.createDirectories(directory.resolve(task.id))
        if (!Files.isDirectory(workspace, NOFOLLOW_LINKS)) throw LeviaException(FailureCode.STORAGE)
        if (task.source.website == Website.LOCAL) throw LeviaException(FailureCode.REMOVED)
        val verified = if (checkpoint == null || refresh) {
            acquire(task, workspace, stage, trace, prepared).also(save)
        } else {
            stage(task.id, Stage.RESOLVING, null)
            try {
                for (expected in checkpoint.streams + listOfNotNull(checkpoint.subtitle)) {
                    val input = workspace.resolve(expected.relativeName)
                    if (fingerprint(workspace, input) != expected) throw LeviaException(FailureCode.VERIFICATION)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                cleanup(task)
                save(null)
                if (checkpoint.format == OutputFormat.GIF && task.options.gif.sizeLimitMb != null) throw LeviaException(FailureCode.GIF_CACHE)
                throw failure
            }
            stage(task.id, Stage.READY, null)
            checkpoint
        }
        val inputs = verified.streams.map { workspace.resolve(it.relativeName) }
        val source = inputs.first()
        val publisher = publisher.forTask(task)
        if (fresh && task.options.image) {
            val ext = originalImageExtension(source)
            currentCoroutineContext().ensureActive()
            stage(task.id, Stage.FINALIZING, null)
            return withContext(NonCancellable) {
                if (published.isNotEmpty()) {
                    if (published.singleOrNull()?.sha256 != verified.streams.single().sha256 ||
                        publisher.inspect(published.first()) != FileCheck.VERIFIED) throw LeviaException(FailureCode.VERIFICATION)
                    published
                } else listOf(publisher.publish(source, verified.base, ext)).also(record)
            }
        }
        val first = processor.probe(source)
        val requested = if (verified.format == OutputFormat.SOURCE && task.options.quality == Quality.AUDIO)
            OutputFormat.AAC else verified.format
        val format = first.target(requested)
        val base = OutputNames.base(task, verified.base)
        val output = processing.withPermit {
            val result = workspace.resolve("result.${format.suffix}")
            if (format == OutputFormat.GIF) {
                stage(task.id, Stage.CONVERTING, null)
                processor.gif(source, result, task.options.gif) { stage(task.id, Stage.CONVERTING, Progress(gif = it)) }
                result
            } else {
                stage(task.id, if (format.audioOnly) Stage.CONVERTING else Stage.MERGING, null)
                // A pinned two-stream Douyin task is a video + higher-bitrate AAC pair. Validate it
                // even when the first file lost its audio track, so it fails for reselection instead
                // of taking the unverified map-from-two-inputs path.
                processor.render(inputs, result, format, task.options.audio, first,
                    copyPair = fresh && inputs.size == 2 && task.options.streams.size == 2 && !format.audioOnly)
            }
        }
        val original = if (task.options.gif.keepSource && format == OutputFormat.GIF) {
            if (first.extension == "mp4") source else processing.withPermit {
                processor.render(listOf(source), workspace.resolve("original.mp4"), OutputFormat.MP4, task.options.audio, first)
            }
        } else null
        currentCoroutineContext().ensureActive()
        stage(task.id, Stage.FINALIZING, null)
        return withContext(NonCancellable) {
            val files = mutableListOf<Artifact>()
            suspend fun commit(file: Path, suffix: String, stem: String = base) {
                val prior = published.getOrNull(files.size)
                val artifact = if (prior == null) {
                    publisher.publish(file, stem, suffix)
                } else {
                    if (publisher.inspect(prior) != FileCheck.VERIFIED ||
                        prior.sha256 != Files.newInputStream(file).use { it.sha256() }
                    ) throw LeviaException(FailureCode.VERIFICATION)
                    prior
                }
                files.add(artifact)
                if (prior == null) record(files.toList())
            }
            if (format == OutputFormat.GIF) task.options.gif.limitBytes?.let { limit ->
                if (Files.size(output) !in 1L..limit) throw LeviaException(FailureCode.VERIFICATION)
            }
            commit(output, format.suffix)
            if (original != null) commit(original, "mp4")
            verified.subtitle?.let { saved ->
                val track = requireNotNull(task.options.subtitle)
                commit(workspace.resolve(saved.relativeName), track.ext,
                    files.first().name.substringBeforeLast('.') + "." + track.language)
            }
            files.toList()
        }
    }

    fun cleanup(task: TaskSpec) {
        val target = directory.resolve(task.id)
        if (Files.isDirectory(target, NOFOLLOW_LINKS)) {
            Files.walk(target).use { entries ->
                entries.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }
}
