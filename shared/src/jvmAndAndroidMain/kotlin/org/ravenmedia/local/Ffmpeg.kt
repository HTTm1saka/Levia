// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import java.io.DataInputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.ravenmedia.core.FailureCode
import org.ravenmedia.core.GifOptions
import org.ravenmedia.core.AvcEncoder
import org.ravenmedia.core.EngineSettings
import org.ravenmedia.core.EngineOption
import org.ravenmedia.core.DownloadOptions
import org.ravenmedia.core.OutputFormat
import org.ravenmedia.core.RavenException

data class VideoProbe(val container: String, val frames: Long?, val duration: Double?, val width: Int?, val height: Int?, val transfer: String? = null)

class Ffmpeg(private val components: LocalComponents, private val settings: EngineSettings = EngineSettings()) {
    suspend fun probe(input: Path, countFrames: Boolean = false): VideoProbe {
        val result = StringBuilder()
        val options = settings.tokens(EngineOption.PROBE_BYTES, EngineOption.ANALYZE_MICROS) +
            if (countFrames) listOf("-count_frames") else emptyList()
        val code = components.processes.execute(components.ffprobe, listOf("-v", "error", "-protocol_whitelist", "file", "-format_whitelist", containers) +
            options + listOf("-show_entries", "format=format_name,duration:stream=codec_type,width,height,nb_read_frames,color_transfer",
                "-of", "json", "-i", input.toString()), input.parent, 300_000) { line ->
            if (result.length < 65_536) result.appendLine(line)
        }
        if (code != 0) throw RavenException(FailureCode.VERIFICATION)
        val probe = runCatching { Json.parseToJsonElement(result.toString()).jsonObject }.getOrNull()
            ?: throw RavenException(FailureCode.VERIFICATION)
        val format = probe.getValue("format").jsonObject
        val stream = probe.getValue("streams").jsonArray.map { it.jsonObject }
            .firstOrNull { it.string("codec_type") == "video" }
        return VideoProbe(format.string("format_name") ?: throw RavenException(FailureCode.VERIFICATION),
            stream?.long("nb_read_frames"), format.double("duration"), stream?.int("width"), stream?.int("height"), stream?.string("color_transfer"))
    }

    suspend fun extension(input: Path): String {
        val format = probe(input).container.split(',')
        val hint = input.fileName.toString().substringAfterLast('.').lowercase()
        return when {
            "mp4" in format -> if (hint in setOf("m4a", "mov", "3gp")) hint else "mp4"
            "matroska" in format -> if (hint == "webm") hint else "mkv"
            "mpegts" in format -> "ts"
            "apng" in format -> "apng"
            "webp_anim" in format -> "webp"
            "ogg" in format -> if (hint == "opus") hint else "ogg"
            format.first() in setOf("gif", "mp3", "flac", "wav", "aac", "avi", "flv") -> format.first()
            else -> throw RavenException(FailureCode.UNSUPPORTED)
        }
    }

    suspend fun gif(input: Path, output: Path, options: GifOptions) {
        val source = probe(input, countFrames = true)
        if (source.width == null || source.height == null) throw RavenException(FailureCode.UNSUPPORTED)
        val filters = buildList {
            options.fps?.let { add("fps=$it") }
            options.width?.let { add("scale=$it:-1:flags=lanczos") }
            add("split[frames][palette];[palette]palettegen=max_colors=${options.colors}[colors];" +
                "[frames][colors]paletteuse=dither=${options.dither.filterName}")
        }.joinToString(",")
        val timing = buildList {
            options.startMillis?.let { addAll(listOf("-ss", millis(it))) }
            options.durationMillis?.let { addAll(listOf("-t", millis(it))) }
        }
        transcode(output, timing + inputArgs(input) + listOf(
            "-filter_complex", filters, "-filter_complex_threads", "1", "-an", "-loop", options.loops.toString(),
        ))
        verifyGif(output, source, options)
    }

    suspend fun merge(video: Path, audio: Path, output: Path) {
        transcode(output, inputArgs(video) + inputArgs(audio) + listOf("-map", "0:v:0", "-map", "1:a:0", "-c", "copy"))
        probe(output)
    }

    suspend fun availableEncoders(directory: Path): List<AvcEncoder> = withContext(Dispatchers.IO) {
        AvcEncoder.entries.filter { encoder ->
            encoder != AvcEncoder.AUTO && components.processes.execute(components.ffmpeg, listOf(
                "-nostdin", "-loglevel", "error", "-f", "lavfi", "-i", "color=s=320x240:r=12",
                "-frames:v", "3", "-c:v", encoder.id, "-f", "null", "-",
            ), directory, 30_000) {} == 0
        }
    }

    suspend fun convert(inputs: List<Path>, output: Path, options: DownloadOptions): Boolean {
        val format = requireNotNull(options.format)
        val source = probe(inputs.first())
        if (!format.audioOnly && (source.width == null || source.transfer in setOf("smpte2084", "arib-std-b67"))) {
            throw RavenException(FailureCode.UNSUPPORTED)
        }
        val args = inputs.flatMap(::inputArgs) + when {
            format.audioOnly -> listOf("-map", "${inputs.lastIndex}:a:0", "-vn")
            format in setOf(OutputFormat.APNG, OutputFormat.WEBP) -> listOf("-map", "0:v:0", "-an")
            else -> listOf("-map", "0:v:0", "-map", "${inputs.lastIndex}:a:0?")
        }
        val codecs = when (format) {
            OutputFormat.MP3 -> listOf("-c:a", "libmp3lame", "-q:a", "2")
            OutputFormat.FLAC -> listOf("-c:a", "flac")
            OutputFormat.OPUS -> listOf("-c:a", "libopus")
            OutputFormat.AAC -> listOf("-c:a", "aac", "-b:a", "192k")
            OutputFormat.WEBM -> listOf("-c:v", "libvpx-vp9", "-c:a", "libopus")
            OutputFormat.WEBP -> listOf("-c:v", "libwebp_anim", "-loop", "0")
            OutputFormat.APNG -> listOf("-c:v", "apng", "-plays", "0", "-f", "apng")
            OutputFormat.MP4, OutputFormat.MKV -> null
            else -> throw RavenException(FailureCode.UNSUPPORTED)
        }
        if (codecs != null) {
            transcode(output, args + codecs)
            if (format in setOf(OutputFormat.APNG, OutputFormat.WEBP) && (probe(output, true).frames ?: 0) < 2) {
                throw RavenException(FailureCode.VERIFICATION)
            }
            return false
        }
        val available = availableEncoders(output.parent)
        val chosen = if (options.encoder == AvcEncoder.AUTO) available.firstOrNull() else options.encoder
        if (chosen == null || chosen !in available) throw RavenException(FailureCode.UNSUPPORTED)
        suspend fun encode(encoder: AvcEncoder) {
            transcode(output, args + listOf("-c:v", encoder.id, "-pix_fmt", "yuv420p", "-c:a", "aac"))
        }
        try {
            encode(chosen)
            return false
        } catch (failure: RavenException) {
            if (failure.code != FailureCode.PROCESS || options.encoder != AvcEncoder.AUTO ||
                chosen == AvcEncoder.CPU || AvcEncoder.CPU !in available) throw failure
            encode(AvcEncoder.CPU)
            return true
        }
    }

    private suspend fun transcode(output: Path, arguments: List<String>) {
        val code = components.processes.execute(components.ffmpeg,
            listOf("-nostdin", "-hide_banner", "-loglevel", "error", "-y") + arguments + settings.tokens(EngineOption.THREADS) + output.toString(),
            output.parent, 3_600_000) {}
        if (code != 0) throw RavenException(FailureCode.PROCESS)
    }

    private val containers = "mov,mp4,m4a,3gp,3g2,mj2,matroska,webm,avi,mpegts,mpeg,ogg,flac,wav,mp3,aac,gif,flv,apng,webp_anim"
    private fun inputArgs(path: Path) = listOf("-protocol_whitelist", "file", "-format_whitelist", containers, "-i", path.toString())

    private fun millis(value: Long): String = "${value / 1000}.${(value % 1000).toString().padStart(3, '0')}"

    private suspend fun verifyGif(output: Path, source: VideoProbe, options: GifOptions) {
        val result = probe(output, countFrames = true)
        val loop = withContext(Dispatchers.IO) {
            DataInputStream(Files.newInputStream(output)).use { gifLoop(it) }
        }
        val expectedDuration = source.duration?.let { total ->
            val available = (total - (options.startMillis ?: 0) / 1000.0).coerceAtLeast(0.0)
            options.durationMillis?.let { minOf(available, it / 1000.0) } ?: available
        }
        val durationMatches = result.duration?.let {
            it > 0 && (expectedDuration == null || kotlin.math.abs(it - expectedDuration) <= maxOf(0.25, expectedDuration * 0.05))
        } ?: false
        if (result.container != "gif" || (result.frames ?: 0) < (if ((source.frames ?: 0) > 1) 2 else 1) || !durationMatches ||
            result.width != (options.width ?: source.width) || loop != options.loops) {
            throw RavenException(FailureCode.VERIFICATION)
        }
    }

    private fun gifLoop(input: DataInputStream): Int {
        val signature = ByteArray(6).also(input::readFully).decodeToString()
        if (signature != "GIF87a" && signature != "GIF89a") throw RavenException(FailureCode.VERIFICATION)
        input.skipBytes(4)
        val packed = input.readUnsignedByte()
        input.skipBytes(2)
        if (packed and 0x80 != 0) input.skipBytes(3 shl (1 + (packed and 7)))
        while (input.readUnsignedByte() == 0x21) {
            val extension = input.readUnsignedByte()
            var size = input.readUnsignedByte()
            if (extension == 0xff && size == 11) {
                val app = ByteArray(size).also(input::readFully).decodeToString()
                size = input.readUnsignedByte()
                if (app == "NETSCAPE2.0" && size == 3 && input.readUnsignedByte() == 1) {
                    return input.readUnsignedByte() or (input.readUnsignedByte() shl 8)
                }
            }
            while (size != 0) {
                input.skipBytes(size)
                size = input.readUnsignedByte()
            }
        }
        return -1
    }
}
