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
import org.ravenmedia.core.*

data class VideoProbe(
    val container: String, val frames: Long?, val duration: Double?, val width: Int?, val height: Int?,
    val video: String?, val audio: String?, val majorBrand: String?, val tracks: Int,
    val audioBps: Long? = null, val audioDuration: Double? = null, val audioStart: Double? = null,
    val videoStart: Double? = null, val videoDuration: Double? = null,
) {
    fun target(request: OutputFormat) = when {
        request != OutputFormat.SOURCE -> request
        video == null -> OutputFormat.AAC
        mp4Video(video) -> OutputFormat.MP4
        else -> OutputFormat.MKV
    }

    val extension get() = when {
        "mp4" in container.split(',') && majorBrand in setOf("isom", "iso2", "iso4", "iso5", "iso6", "mp41", "mp42", "avc1", "dash", "M4A") ->
            if (video == null && audio == "aac") "m4a" else if (video != null) "mp4" else null
        "matroska" in container.split(',') && video != null -> "mkv"
        container == "ogg" && audio == "opus" && video == null -> "opus"
        container == audio && audio in setOf("flac", "mp3") && video == null -> audio
        container == "gif" && video == "gif" -> "gif"
        else -> null
    }
}

class Ffmpeg(private val components: LocalComponents) {
    suspend fun probe(input: Path, countFrames: Boolean = false): VideoProbe {
        val result = StringBuilder()
        val options = if (countFrames) listOf("-count_frames") else emptyList()
        val code = components.processes.execute(components.ffprobe, listOf("-v", "error", "-protocol_whitelist", "file", "-format_whitelist", containers) +
            options + listOf("-show_entries", "format=format_name,duration:format_tags=major_brand:stream=codec_type,codec_name,width,height,nb_read_frames,bit_rate,duration,start_time:stream_disposition=attached_pic",
                "-of", "json", "-i", input.toString()), input.parent, 300_000) { line ->
            if (result.length < 65_536) result.appendLine(line)
        }
        if (code != 0) throw RavenException(FailureCode.VERIFICATION)
        val probe = runCatching { Json.parseToJsonElement(result.toString()).jsonObject }.getOrNull()
            ?: throw RavenException(FailureCode.VERIFICATION)
        val format = probe.getValue("format").jsonObject
        val tracks = probe.getValue("streams").jsonArray.map { it.jsonObject }
        val stream = tracks.firstOrNull {
            it.string("codec_type") == "video" && it["disposition"]?.jsonObject?.int("attached_pic") != 1
        }
        val audio = tracks.firstOrNull { it.string("codec_type") == "audio" }
        if (stream == null && audio == null) throw RavenException(FailureCode.VERIFICATION)
        return VideoProbe(format.string("format_name") ?: throw RavenException(FailureCode.VERIFICATION),
            stream?.long("nb_read_frames"), format.double("duration"), stream?.int("width"), stream?.int("height"),
            stream?.string("codec_name"), audio?.string("codec_name"), format["tags"]?.jsonObject?.string("major_brand")?.trim(), tracks.size,
            audio?.long("bit_rate"), audio?.double("duration"), audio?.double("start_time"),
            stream?.double("start_time"), stream?.double("duration"))
    }

    suspend fun gif(input: Path, output: Path, options: GifOptions) {
        val source = probe(input, countFrames = true)
        if (source.width == null || source.height == null) throw RavenException(FailureCode.UNSUPPORTED)
        val filters = buildList {
            options.fps?.let { add("fps=$it") }
            options.width?.let { add("scale=$it:-1:flags=lanczos") }
            add("split[frames][palette];[palette]palettegen=max_colors=256[colors];" +
                "[frames][colors]paletteuse=dither=sierra2_4a")
        }.joinToString(",")
        transcode(output, inputArgs(input) + listOf(
            "-filter_complex", filters, "-filter_complex_threads", "1", "-an", "-loop", "0",
        ))
        verifyGif(output, source, options)
    }

    suspend fun render(inputs: List<Path>, output: Path, format: OutputFormat, audio: AudioSettings,
                       knownSource: VideoProbe? = null, copyPair: Boolean = false): Path {
        val source = knownSource ?: probe(inputs.first())
        val sound = if (inputs.size > 1) probe(inputs.last()) else source
        if ((inputs.size > 1 || format.audioOnly) && sound.audio == null)
            throw RavenException(FailureCode.VERIFICATION)
        if (!format.audioOnly && (source.video == null || (format == OutputFormat.MP4 && !mp4Video(source.video))))
            throw RavenException(FailureCode.INCOMPATIBLE)
        if (copyPair) {
            fun aligned(a: Double?, b: Double?) = a != null && b != null && kotlin.math.abs(a - b) <= 0.080
            if (inputs.size != 2 || format !in setOf(OutputFormat.MP4, OutputFormat.MKV) ||
                source.audio != "aac" || sound.audio != "aac" ||
                !aligned(source.videoStart, sound.audioStart) || !aligned(source.videoDuration, sound.audioDuration) ||
                !aligned(source.audioDuration, sound.audioDuration) || !aligned(source.audioStart, sound.audioStart) ||
                source.audioBps == null || sound.audioBps == null || sound.audioBps <= source.audioBps)
                throw RavenException(FailureCode.SELECTION)
        }
        val codec = when (format) {
            OutputFormat.AAC -> "aac"
            OutputFormat.MP3 -> "mp3"
            OutputFormat.OPUS -> "opus"
            OutputFormat.FLAC -> "flac"
            OutputFormat.MP4 -> sound.audio?.let { "aac" }
            OutputFormat.MKV -> sound.audio
            else -> throw RavenException(FailureCode.UNSUPPORTED)
        }
        // Matroska and WebM share an FFprobe identifier. Always explicitly mux MKV.
        if (inputs.size == 1 && format != OutputFormat.MKV && source.extension == format.suffix &&
            source.tracks == listOfNotNull(source.video, source.audio).size && codec == sound.audio &&
            (!format.audioOnly || source.video == null)) return inputs.first()
        val args = inputs.flatMap(::inputArgs) + buildList {
            if (format.audioOnly) add("-vn") else addAll(listOf("-map", "0:V:0", "-c:v", "copy"))
            if (codec != null) {
                addAll(listOf("-map", "${inputs.lastIndex}:a:0"))
                addAll(when {
                    sound.audio == codec -> listOf("-c:a", "copy")
                    codec == "aac" -> listOf("-c:a", "aac", "-b:a", "${audio.aac}k")
                    codec == "mp3" -> listOf("-c:a", "libmp3lame", "-b:a", "${audio.mp3}k")
                    codec == "opus" -> listOf("-c:a", "libopus", "-b:a", "${audio.opus}k")
                    codec == "flac" -> listOf("-c:a", "flac", "-compression_level", audio.flac.toString())
                    else -> throw RavenException(FailureCode.UNSUPPORTED)
                })
            }
        }
        transcode(output, args)
        val actual = probe(output)
        if (actual.extension != format.suffix || actual.audio != codec ||
            (if (format.audioOnly) actual.video != null else actual.video != source.video ||
                actual.width != source.width || actual.height != source.height))
            throw RavenException(FailureCode.VERIFICATION)
        return output
    }

    private suspend fun transcode(output: Path, arguments: List<String>) {
        val code = components.processes.execute(components.ffmpeg,
            listOf("-nostdin", "-hide_banner", "-loglevel", "error", "-y") + arguments + output.toString(),
            output.parent, 3_600_000) {}
        if (code != 0) throw RavenException(FailureCode.PROCESS)
    }

    private val containers = "mov,mp4,m4a,3gp,3g2,mj2,matroska,webm,avi,mpegts,mpeg,ogg,flac,wav,mp3,aac,gif,flv,apng,webp_anim"
    private fun inputArgs(path: Path) = listOf("-protocol_whitelist", "file", "-format_whitelist", containers, "-i", path.toString())

    private suspend fun verifyGif(output: Path, source: VideoProbe, options: GifOptions) {
        val result = probe(output, countFrames = true)
        val loop = withContext(Dispatchers.IO) {
            DataInputStream(Files.newInputStream(output)).use { gifLoop(it) }
        }
        val expectedDuration = source.duration
        val expectedHeight = if (options.width == null) source.height?.toDouble() else
            source.height!! * options.width.toDouble() / source.width!!
        val durationMatches = result.duration?.let {
            it > 0 && (expectedDuration == null || kotlin.math.abs(it - expectedDuration) <= maxOf(0.25, expectedDuration * 0.05))
        } ?: false
        if (result.container != "gif" || (result.frames ?: 0) < (if ((source.frames ?: 0) > 1) 2 else 1) || !durationMatches ||
            result.width != (options.width ?: source.width) || loop != 0 || result.height == null ||
            expectedHeight == null || kotlin.math.abs(result.height - expectedHeight.toDouble()) > 1) {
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
