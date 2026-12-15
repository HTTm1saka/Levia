// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.ravenmedia.core.*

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
    private val components: LocalComponents,
    private val publisher: Publisher,
    private val localName: (String) -> String = { it.substringAfterLast('/').substringAfterLast('\\') },
    private val readLocal: suspend (String, Path) -> Unit,
) {
    private val processing = Semaphore(1)
    private val resolving = Semaphore(2)

    internal fun prepare(scope: CoroutineScope, link: SourceLink, index: Int?, settings: EngineSettings,
                         trace: ((RequestTrace) -> Unit)?) =
        PreparedDownload(scope, directory, components, link, index, settings, trace)

    private fun coverPath(task: TaskSpec) = directory.resolve("${task.id}.cover")
    internal fun cover(task: TaskSpec): ByteArray? = runCatching {
        val path = coverPath(task)
        if (Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) in 1..2_097_152L)
            Files.readAllBytes(path) else null
    }.getOrNull()
    internal fun forgetCover(task: TaskSpec) { Files.deleteIfExists(coverPath(task)) }

    suspend fun verify(files: List<Artifact>): FileCheck =
        files.map { publisher.inspect(it) }.minByOrNull { it.ordinal } ?: FileCheck.MISSING

    suspend fun encoders() = Ffmpeg(components).availableEncoders(directory)

    suspend fun preview(link: SourceLink, index: Int? = null, engine: YtDlp? = null, offset: Int = 0,
                        trace: ((RequestTrace) -> Unit)? = null): MediaItem = withContext(Dispatchers.IO) {
        resolving.withPermit {
            val work = Files.createTempDirectory(directory, "lookup")
            try {
                val extractor = engine ?: YtDlp(components, trace = trace)
                extractor.resolve(link, work, index, offset)
            } finally {
                work.toFile().deleteRecursively()
            }
        }
    }

    private suspend fun fingerprint(workspace: Path, file: Path): CachedStream {
        if (!Files.isDirectory(file.parent, NOFOLLOW_LINKS) || !Files.isRegularFile(file, NOFOLLOW_LINKS) ||
            !file.toRealPath().startsWith(workspace.toRealPath()) || Files.size(file) == 0L
        ) throw RavenException(FailureCode.VERIFICATION)
        val hash = Files.newInputStream(file).use { it.sha256() }
        return CachedStream(workspace.relativize(file).toString().replace('\\', '/'), Files.size(file),
            hash)
    }

    private suspend fun acquire(
        task: TaskSpec, workspace: Path, stage: (String, Stage, Progress?) -> Unit, trace: ((RequestTrace) -> Unit)?,
        prepared: PreparedDownload?,
    ): SourceCheckpoint {
        val engine = YtDlp(components, task.options.engine, trace)
        val local = task.source.website == Website.LOCAL
        stage(task.id, Stage.RESOLVING, null)
        if (!local && WebLinks.parseOne(task.source.url) != task.source) throw RavenException(FailureCode.INVALID_LINK)
        lateinit var item: MediaItem
        lateinit var selected: List<MediaStream>
        lateinit var base: String
        var last = 0L
        fun choose(value: MediaItem): List<MediaStream> {
            if (value.entries.isNotEmpty()) throw RavenException(FailureCode.SELECTION)
            item = value
            selected = if (local) emptyList() else item.select(task.options)
            base = NameTemplate.render(task, item, selected.firstOrNull())
            val poster = workspace.resolve("poster.img")
            if (!local && Files.isRegularFile(poster, NOFOLLOW_LINKS)) runCatching {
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
        val inputs = if (local) {
            choose(MediaItem(task.id, localName(task.source.url).substringBeforeLast('.'),
                MediaType(MediaKind.UNKNOWN), null, emptyList()))
            val input = workspace.resolve("local.media")
            if (!Files.exists(input, NOFOLLOW_LINKS)) {
                val temporary = workspace.resolve("copy.part")
                Files.deleteIfExists(temporary)
                readLocal(task.source.url, temporary)
                Files.move(temporary, input)
            }
            listOf(input)
        } else if (components.onePass) {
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
                    ?: engine.acquire(task.source, workspace, task.options.mediaIndex, selection, progress = ::progress)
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
        val mp4 = selected.size == 2 && selected.first().extension == "mp4" && selected.last().extension in setOf("m4a", "mp4")
        return SourceCheckpoint(inputs.map { fingerprint(workspace, it) }, base, task.options.output(item), mp4)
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
    ): Pair<List<Artifact>, Boolean> {
        val processor = Ffmpeg(components, task.options.engine)
        val workspace = Files.createDirectories(directory.resolve(task.id))
        if (!Files.isDirectory(workspace, NOFOLLOW_LINKS)) throw RavenException(FailureCode.STORAGE)
        val local = task.source.website == Website.LOCAL
        val verified = if (checkpoint == null) {
            acquire(task, workspace, stage, trace, prepared).also(save)
        } else {
            stage(task.id, Stage.RESOLVING, null)
            try {
                for (expected in checkpoint.streams) {
                    val input = workspace.resolve(expected.relativeName)
                    if (fingerprint(workspace, input) != expected) throw RavenException(FailureCode.VERIFICATION)
                }
            } catch (failure: RavenException) {
                cleanup(task)
                save(null)
                throw failure
            }
            stage(task.id, Stage.READY, null)
            checkpoint
        }
        val inputs = verified.streams.map { workspace.resolve(it.relativeName) }
        val source = inputs.first()
        val format = verified.format
        val base = OutputNames.base(task, verified.base)
        var fallback = false
        val output = when {
            format == OutputFormat.GIF -> processing.withPermit {
                stage(task.id, Stage.CONVERTING, null)
                workspace.resolve("result.gif").also { processor.gif(source, it, task.options.gif) }
            }
            format != OutputFormat.SOURCE -> processing.withPermit {
                stage(task.id, Stage.CONVERTING, null)
                workspace.resolve("result.${format.suffix}").also { fallback = processor.convert(inputs, it, task.options) }
            }
            inputs.size == 2 -> processing.withPermit {
                stage(task.id, Stage.MERGING, null)
                workspace.resolve(if (verified.mergeAsMp4) "result.mp4" else "result.mkv").also { processor.merge(source, inputs.last(), it) }
            }
            else -> source
        }
        val extension = processor.extension(output)
        if (format != OutputFormat.SOURCE && format.suffix != extension) throw RavenException(FailureCode.VERIFICATION)
        currentCoroutineContext().ensureActive()
        stage(task.id, Stage.FINALIZING, null)
        return withContext(NonCancellable) {
            val files = mutableListOf<Artifact>()
            suspend fun commit(file: Path, suffix: String) {
                val prior = published.getOrNull(files.size)
                val artifact = if (prior == null) {
                    publisher.publish(file, base, suffix)
                } else {
                    if (publisher.inspect(prior) != FileCheck.VERIFIED ||
                        prior.sha256 != Files.newInputStream(file).use { it.sha256() }
                    ) throw RavenException(FailureCode.VERIFICATION)
                    prior
                }
                files.add(artifact)
                if (prior == null) record(files.toList())
            }
            commit(output, extension)
            if (!local && task.options.gif.keepSource && extension == "gif" && output != source) {
                commit(source, processor.extension(source))
            }
            files.toList() to fallback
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
