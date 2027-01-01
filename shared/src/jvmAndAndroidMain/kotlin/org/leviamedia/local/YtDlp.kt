// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.leviamedia.core.FailureCode
import org.leviamedia.core.EngineSettings
import org.leviamedia.core.EngineOption
import org.leviamedia.core.MediaItem
import org.leviamedia.core.NetworkDetail
import org.leviamedia.core.RequestTrace
import org.leviamedia.core.Stage
import org.leviamedia.core.SubtitleTrack
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import org.leviamedia.core.MediaKind
import org.leviamedia.core.MediaStream
import org.leviamedia.core.MediaType
import org.leviamedia.core.Progress
import org.leviamedia.core.LeviaException
import org.leviamedia.core.SourceLink
import org.leviamedia.core.Website
import org.leviamedia.core.DownloadOptions
import org.leviamedia.core.Watermark

// Python and the host can sample the same Windows wall clock at different
// resolutions. Correct only small leads on live messages, never stored history.
// A later extractor decision must reuse the HTTP response's corrected start.
internal class TraceClock {
    private val corrections = linkedMapOf<Int, Long>()

    fun start(row: RequestTrace, received: Long): Long {
        corrections[row.number]?.let { return it }
        if (row.started - received !in 1L..1000L) return row.started
        // Keep at most the number of requests retained in diagnostics.
        if (corrections.size >= 64) corrections.remove(corrections.keys.first())
        corrections[row.number] = received
        return received
    }
}

class YtDlp(private val components: LocalComponents, private val settings: EngineSettings = EngineSettings(),
            private val trace: ((RequestTrace) -> Unit)? = null) {
    internal var onCanonical: ((SourceLink) -> Unit)? = null
    internal var options = DownloadOptions()
    internal var cookies: SiteCookies? = null

    private fun source(link: SourceLink): List<String> {
        val bili = link.website == Website.BILIBILI && options.useCookie
        if (!bili && link.website != Website.DOUYIN) return listOf(link.url)
        val header = if (options.useCookie) cookies?.takeIf { it.site == link.website }?.header()
            ?: throw LeviaException(FailureCode.COOKIE_INVALID) else ""
        if (bili) return listOf(link.url + "\n" + header, "--bili-cookie")
        return buildList {
            add(link.url + "\n" + header)
            add("--douyin")
            if (options.webParser) add("--web")
            val pinned = options.streams.singleOrNull()?.startsWith("browser_") == true
            if (components.browserPlayback != null && !options.useCookie && options.webParser &&
                (pinned || (options.preferClean && options.streams.isEmpty()))) {
                add("--browser")
                if (pinned) add("--browser-pinned")
            }
            if (options.streams.isEmpty()) add("--auto-quality")
            if ("{title}" in options.nameTemplate) add("--title")
        }
    }

    suspend fun thumbnail(url: String, directory: Path): ByteArray =
        java.util.Base64.getDecoder().decode(invoke("resolve", directory,
            listOf(url + "\n", "--douyin", "--thumbnail")).jsonPrimitive.content)

    private val runs = java.util.concurrent.atomic.AtomicInteger()
    suspend fun version(directory: Path, smoke: Boolean = false): String =
        invoke(if (smoke) "smoke" else "version", directory, emptyList()).jsonPrimitive.content

    suspend fun resolve(link: SourceLink, directory: Path, index: Int? = null, offset: Int = 0): MediaItem {
        val arguments = source(link) + listOf("--offset", offset.toString()) + if (index == null) emptyList() else listOf("--index", index.toString())
        return invoke("resolve", directory, arguments).jsonObject.toMedia(link.website)
    }

    // Ask Kotlin to select formats from the same extraction that will do the transfer.
    // The child retains signed stream URLs and headers only in memory.
    suspend fun acquire(link: SourceLink, workspace: Path, index: Int?,
                        select: suspend (MediaItem) -> List<MediaStream>, preview: Boolean = false,
                        subtitle: () -> SubtitleTrack? = { null },
                        progress: (Progress) -> Unit): List<Path> {
        val selected = AtomicReference<List<MediaStream>>()
        val args = source(link) + (if (index == null) emptyList() else listOf("--index", index.toString())) +
            (components.aria2c?.takeUnless { link.website == Website.DOUYIN }?.let { listOf("--aria2c", it.toString()) } ?: emptyList()) +
            (if (preview) listOf("--preview") else emptyList())
        invoke("acquire", workspace, args, progress) { data ->
            val formats = select(Json.parseToJsonElement(data).jsonObject.toMedia(link.website))
            if (!selected.compareAndSet(null, formats)) throw LeviaException(FailureCode.PROCESS)
            val ids = formats.map { it.id }
            val track = subtitle()
            if (track == null) Json.encodeToString(ids) else buildJsonObject {
                put("streams", Json.encodeToJsonElement(ids))
                put("subtitle", Json.encodeToJsonElement(track))
            }.toString()
        }
        val formats = selected.get() ?: throw LeviaException(FailureCode.SELECTION)
        return formats.mapIndexed { ordinal, stream ->
            completedStream(workspace.resolve("stream-$ordinal-${stream.id}"))
        }
    }

    suspend fun download(
        link: SourceLink,
        directory: Path,
        stream: MediaStream,
        index: Int?,
        mediaId: String,
        progress: (Progress) -> Unit,
    ): Path = withContext(Dispatchers.IO) {
        Files.createDirectories(directory)
        require(!Files.isSymbolicLink(directory))
        val arguments = listOf(link.url, stream.id, "--media-id", mediaId) +
            if (index == null) emptyList() else listOf("--index", index.toString())
        invoke("download", directory, arguments, progress)
        completedStream(directory)
    }

    private fun completedStream(directory: Path): Path {
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) throw LeviaException(FailureCode.VERIFICATION)
        return Files.list(directory).use { entries ->
            entries.iterator().asSequence().filter {
                it.fileName.toString().matches(Regex("raw\\.[a-z0-9]{1,12}")) &&
                    Files.isRegularFile(it, NOFOLLOW_LINKS) && Files.size(it) > 0
            }.singleOrNull()
        } ?: throw LeviaException(FailureCode.VERIFICATION)
    }

    private suspend fun invoke(
        action: String,
        directory: Path,
        arguments: List<String>,
        progress: (Progress) -> Unit = {},
        select: (suspend (String) -> String)? = null,
    ): JsonElement {
        val run = runs.incrementAndGet()
        val requestClock = TraceClock()
        val result = AtomicReference<JsonElement>()
        val failure = AtomicReference<FailureCode>()
        val detail = AtomicReference<NetworkDetail>()
        val command = listOf(
            "-s", "-B", components.bridge.toString(), components.ytDlpArchive.toString(),
            components.ejsArchive?.toString() ?: "-", components.jsRuntime ?: "-", action,
        ) + arguments.drop(1) + (if (trace != null && action != "version" && action != "smoke") listOf("--trace") else emptyList()) +
            settings.tokens(EngineOption.RATE, EngineOption.TIMEOUT, EngineOption.FRAGMENTS)
        var downloading = action == "download"
        val callback: (suspend (String) -> String)? = if ("--browser" !in arguments) select else { data ->
            if (data.startsWith("browser:")) {
                val id = data.removePrefix("browser:")
                val answer = try {
                    if (id.matches(Regex("[0-9]{1,24}"))) components.browserPlayback?.invoke(id) else null
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) { null }
                answer?.takeIf { it.length <= 12000 && '\n' !in it && '\r' !in it } ?: "null"
            } else select?.invoke(data) ?: "null"
        }
        val exit = components.processes.execute(components.python, command, directory, when (action) {
            "download", "acquire" -> 3_600_000L
            "smoke", "version" -> 20_000L
            else -> 120_000L
        }, arguments.firstOrNull(), callback) { line ->
            if (line.startsWith("LEVIA:")) {
                val message = Json.parseToJsonElement(line.removePrefix("LEVIA:")).jsonArray
                when (message[0].jsonPrimitive.content) {
                    "canonical" -> WebLinks.parseOne(message[1].jsonPrimitive.content)?.takeIf {
                        it.website == Website.DOUYIN
                    }?.let { onCanonical?.invoke(it) }
                    "transfer" -> downloading = true
                    "progress" -> {
                        val data = message[1].jsonObject
                        progress(Progress(data.long("bytes"), data.long("total"), data.double("speed")?.toLong(), data.long("eta")))
                    }
                    "request" -> if (trace != null) {
                        val row = runCatching { Json.decodeFromString<RequestTrace>(message[1].toString()) }.getOrNull()
                        if (row != null) trace.invoke(row.copy(run = run,
                            started = requestClock.start(row, System.currentTimeMillis()),
                            stage = if (downloading) Stage.DOWNLOADING else Stage.RESOLVING))
                    }
                    "detail" -> detail.set(NetworkDetail.entries.find { it.name == message[1].jsonPrimitive.content })
                    "error" -> failure.set(FailureCode.entries.find { it.name == message[1].jsonPrimitive.content })
                    else -> result.set(message[1])
                }
            }
        }
        if (exit != 0) throw LeviaException(failure.get() ?: FailureCode.PROCESS, detail.get())
        return result.get() ?: throw LeviaException(FailureCode.PROCESS)
    }

    private fun JsonObject.toMedia(website: Website): MediaItem {
        val streams = (get("formats") as? JsonArray).orEmpty().mapNotNull {
            val row = it.jsonObject
            val id = row.string("format_id") ?: return@mapNotNull null
            if (!id.matches(Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}"))) return@mapNotNull null
            MediaStream(id, row.string("ext")?.takeUnless { it == "bin" || it == "img" }, row.string("vcodec"), row.string("acodec"),
                row.int("width"), row.int("height"), row.double("fps"),
                row.long("filesize") ?: row.long("filesize_approx"), row.string("language"),
                Watermark.entries.find { mark -> mark.name == row.string("watermark") } ?: Watermark.UNKNOWN,
                row.string("dy_group")?.takeIf { website == Website.DOUYIN && it.matches(Regex("[0-9a-f]{24}")) },
                row.int("dy_audio_bps"), row.long("dy_audio_ms"))
        }
        val children = (get("entries") as? JsonArray).orEmpty().map { it.jsonObject.toMedia(website) }
        val type = when {
            website == Website.DOUYIN && string("kind") == "IMAGE" -> MediaType(MediaKind.IMAGE)
            website == Website.DOUYIN -> MediaType(MediaKind.VIDEO)
            website == Website.X || string("extractor") == "Twitter" -> MediaType.fromXEntity(string("x_type"))
            streams.any { it.videoCodec != "none" && it.videoCodec != null } -> MediaType(MediaKind.VIDEO, "yt-dlp:vcodec")
            streams.any { it.audioCodec != "none" && it.audioCodec != null } -> MediaType(MediaKind.AUDIO, "yt-dlp:acodec")
            else -> MediaType(MediaKind.UNKNOWN)
        }
        return MediaItem(string("id").orEmpty(), string("title"), type, double("duration"), streams, children,
            if (string("extractor") == "Twitter") Website.X else website, int("position"),
            get("subtitles")?.let { Json.decodeFromString<List<SubtitleTrack>>(it.toString()) }.orEmpty(),
            preview = if (website == Website.DOUYIN) string("preview") else null,
            canonical = string("canonical"), album = website == Website.DOUYIN && children.isNotEmpty(),
            available = website != Website.DOUYIN || streams.isNotEmpty() || children.isNotEmpty())
    }
}

internal fun JsonObject.string(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull
internal fun JsonObject.long(key: String): Long? = get(key)?.jsonPrimitive?.longOrNull
internal fun JsonObject.int(key: String): Int? = get(key)?.jsonPrimitive?.intOrNull
internal fun JsonObject.double(key: String): Double? = get(key)?.jsonPrimitive?.doubleOrNull
