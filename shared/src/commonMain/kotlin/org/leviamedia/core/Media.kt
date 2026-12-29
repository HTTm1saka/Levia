// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.core

import kotlinx.serialization.Serializable

@Serializable
enum class Website { BILIBILI, YOUTUBE, X, OTHER, LOCAL, DOUYIN }

@Serializable
data class SourceLink(val url: String, val website: Website)

@Serializable
enum class MediaKind { VIDEO, AUDIO, ANIMATED_GIF, UNKNOWN, IMAGE }

@Serializable
data class MediaType(val kind: MediaKind, val evidence: String? = null) {
    companion object {
        fun fromXEntity(type: String?): MediaType = when (type) {
            "animated_gif" -> MediaType(MediaKind.ANIMATED_GIF, "X:extended_entities.media.type")
            "video" -> MediaType(MediaKind.VIDEO, "X:extended_entities.media.type")
            else -> MediaType(MediaKind.UNKNOWN)
        }
    }
}

@Serializable
enum class Watermark(val label: Label) { CLEAN(Label.CLEAN_SOURCE), MARKED(Label.MARKED), UNKNOWN(Label.MARK_UNKNOWN), BROWSER(Label.BROWSER_SOURCE) }

@Serializable
data class MediaStream(
    val id: String,
    val extension: String?,
    val videoCodec: String?,
    val audioCodec: String?,
    val width: Int?,
    val height: Int?,
    val fps: Double?,
    val sizeEstimate: Long?,
    val language: String?,
    val watermark: Watermark = Watermark.UNKNOWN,
    val playbackGroup: String? = null,
    val audioBps: Int? = null,
    val audioMillis: Long? = null,
)

@Serializable
data class MediaItem(
    val id: String,
    val title: String?,
    val type: MediaType,
    val durationSeconds: Double?,
    val streams: List<MediaStream>,
    val entries: List<MediaItem> = emptyList(),
    val website: Website? = null,
    val position: Int? = null,
    val subtitles: List<SubtitleTrack> = emptyList(),
    @kotlinx.serialization.Transient val preview: String? = null,
    val canonical: String? = null,
    val album: Boolean = false,
    val available: Boolean = true,
)

@Serializable
enum class OutputFormat(val suffix: String, val audioOnly: Boolean = false) {
    SOURCE(""), GIF("gif"), MP4("mp4"), MKV("mkv"), WEBM("webm"), APNG("apng"), WEBP("webp"),
    MP3("mp3", true), FLAC("flac", true), OPUS("opus", true), AAC("m4a", true)
}

val outputs = listOf(OutputFormat.MP4, OutputFormat.MKV, OutputFormat.AAC, OutputFormat.MP3,
    OutputFormat.OPUS, OutputFormat.FLAC, OutputFormat.GIF)
val OutputFormat.title get() = if (this == OutputFormat.AAC) "M4A (AAC)" else name
val OutputFormat.retired get() = this != OutputFormat.SOURCE && this !in outputs

@Serializable
data class SubtitleTrack(val language: String, val ext: String, val automatic: Boolean = false) {
    init {
        require(language.matches(Regex("[a-zA-Z0-9_-]{1,48}")))
        require(ext in setOf("srt", "vtt", "ass", "ssa", "ttml", "json3", "srv1", "srv2", "srv3", "lrc"))
    }
}

@Serializable
data class AudioSettings(val aac: Int = 192, val mp3: Int = 320, val opus: Int = 160, val flac: Int = 5) {
    init {
        require(aac in 64..320 && mp3 in mp3Rates && opus in 32..320 && flac in 0..12)
    }
    companion object {
        val mp3Rates = listOf(64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
    }
}

@Serializable
data class GifOptions(
    val width: Int? = null,
    val fps: Int? = null,
    val keepSource: Boolean = false,
    val sizeLimitMb: Int? = null,
    val preference: GifPreference = GifPreference.BALANCED,
    val maxColors: Int = 256,
    val order: GifOrder = GifOrder.BALANCED,
) {
    init {
        require(sizeLimitMb == null || sizeLimitMb in 1..100)
        require(maxColors in listOf(64, 128, 256))
        require(sizeLimitMb == null || ((width ?: 160) >= 160 && (fps ?: 8) >= 8))
        require(width == null || width in 16..8192)
        require(fps == null || fps in 1..100)
    }
}

@Serializable
data class DownloadOptions(
    val format: OutputFormat? = null,
    val quality: Quality = Quality.BEST,
    val nameTemplate: String = "{title}",
    val engine: EngineSettings = EngineSettings(),
    val audio: AudioSettings = AudioSettings(),
    val allowMixed: Boolean = false,
    val subtitle: SubtitleTrack? = null,
    val streams: List<String> = emptyList(),
    val gif: GifOptions = GifOptions(),
    val mediaIndex: Int? = null,
    val mediaId: String? = null,
    val preferClean: Boolean = true,
    val webParser: Boolean = false,
    val useCookie: Boolean = false,
    val albumDirectory: String? = null,
    val albumDigits: Int = 2,
    val image: Boolean = false,
) {
    init {
        require(nameTemplate.length in 1..160 && NameTemplate.valid(nameTemplate))
        require(albumDirectory == null || albumDirectory.matches(Regex("[0-9]{12}(_[0-9]{2,})?")))
        require(albumDigits in 2..10)
        require(mediaIndex == null || mediaIndex > 0)
        require(streams.size <= 2 && streams.distinct().size == streams.size)
        require(streams.all { it.matches(Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}")) })
    }

    fun output(media: MediaItem): OutputFormat = when {
        format?.audioOnly == true -> format
        quality == Quality.AUDIO -> OutputFormat.AAC
        format != null -> format
        media.type.kind == MediaKind.ANIMATED_GIF -> OutputFormat.GIF
        media.type.kind == MediaKind.AUDIO -> OutputFormat.AAC
        else -> OutputFormat.SOURCE
    }

    fun withQuality(q: Quality) = copy(quality = q, streams = emptyList(),
        format = format?.takeIf { it.audioOnly == (q == Quality.AUDIO) })
    fun withFormat(f: OutputFormat?) = copy(format = f, streams = emptyList(),
        quality = if (f?.audioOnly == true) Quality.AUDIO else if (quality == Quality.AUDIO) Quality.BEST else quality)
}
