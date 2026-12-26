// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.local

import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlinx.coroutines.*
import org.leviamedia.core.*

/** One private extractor session. No signed URL or request header leaves the process. */
class PreparedDownload internal constructor(
    scope: CoroutineScope, directory: Path, components: LocalComponents,
    private val source: SourceLink, private val previewOptions: DownloadOptions, private val settings: EngineSettings,
    private val previewTrace: ((RequestTrace) -> Unit)?,
    private val cookies: SiteCookies?,
) {
    init { require(source.website != Website.DOUYIN) }
    private val cookieVersion = cookies?.updated?.value
    internal val id = UUID.randomUUID().toString()
    private val workspace = directory.resolve(id)
    internal val ready = CompletableDeferred<Pair<MediaItem, ByteArray?>>()
    private val choice = CompletableDeferred<List<MediaStream>>()
    @Volatile private var subtitle: SubtitleTrack? = null
    private var claimed = false
    private var closed = false
    @Volatile private var progress: ((Progress) -> Unit)? = null
    @Volatile private var transferTrace: ((RequestTrace) -> Unit)? = null

    private val result = scope.async(Dispatchers.IO) {
        try {
            Files.createDirectory(workspace)
            val trace: ((RequestTrace) -> Unit)? = if (previewTrace == null) null else { row ->
                if (choice.isCompleted) transferTrace?.invoke(row) else previewTrace.invoke(row)
            }
            val engine = YtDlp(components, settings, trace)
            engine.options = previewOptions
            engine.cookies = cookies
            engine.acquire(source, workspace, previewOptions.mediaIndex, { item ->
                val cover = runCatching { Files.readAllBytes(workspace.resolve("poster.img")) }.getOrNull()
                ready.complete(item to cover)
                if (item.entries.isNotEmpty()) throw LeviaException(FailureCode.SELECTION)
                withTimeoutOrNull(120_000) { choice.await() } ?: throw LeviaException(FailureCode.INTERRUPTED)
            }, preview = true, subtitle = { subtitle }) { progress?.invoke(it) }
        } catch (error: Throwable) {
            ready.completeExceptionally(error)
            throw error
        } finally {
            val discard = synchronized(this@PreparedDownload) {
                closed = true
                !claimed
            }
            if (discard) workspace.toFile().deleteRecursively()
        }
    }

    @Synchronized internal fun claim(link: SourceLink, options: DownloadOptions): Boolean {
        if (closed || claimed || !ready.isCompleted || source != link || options.mediaIndex != previewOptions.mediaIndex ||
            options.useCookie != previewOptions.useCookie || (options.useCookie && cookies?.updated?.value != cookieVersion) ||
            settings != options.engine || !result.isActive) return false
        subtitle = options.subtitle
        claimed = true
        return true
    }

    @Synchronized internal fun abandon() {
        if (!claimed) result.cancel()
    }

    internal suspend fun transfer(
        choose: (MediaItem) -> List<MediaStream>, update: (Progress) -> Unit, trace: ((RequestTrace) -> Unit)?,
    ): List<Path>? {
        if (!result.isActive) return null
        progress = update
        transferTrace = trace
        choice.complete(choose(ready.await().first))
        return result.await()
    }

    internal suspend fun stop() {
        withContext(NonCancellable) { result.cancelAndJoin() }
    }
}
