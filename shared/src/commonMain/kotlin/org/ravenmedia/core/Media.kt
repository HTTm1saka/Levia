// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.core

import kotlinx.serialization.Serializable

@Serializable
enum class Website { BILIBILI, YOUTUBE, X, OTHER, LOCAL }

@Serializable
data class SourceLink(val url: String, val website: Website)

@Serializable
enum class MediaKind { VIDEO, AUDIO, ANIMATED_GIF, UNKNOWN }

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
)

@Serializable
enum class OutputFormat(val suffix: String, val audioOnly: Boolean = false) {
    SOURCE(""), GIF("gif"), MP4("mp4"), MKV("mkv"), WEBM("webm"), APNG("apng"), WEBP("webp"),
    MP3("mp3", true), FLAC("flac", true), OPUS("opus", true), AAC("m4a", true)
}

@Serializable
enum class AvcEncoder(val id: String) {
    AUTO("auto"), NVIDIA("h264_nvenc"), INTEL("h264_qsv"), AMD("h264_amf"),
    MEDIACODEC("h264_mediacodec"), CPU("libx264")
}

@Serializable
enum class GifDither(val filterName: String) {
    AUTOMATIC("sierra2_4a"), BAYER("bayer"), FLOYD_STEINBERG("floyd_steinberg"), NONE("none")
}

@Serializable
data class GifOptions(
    val width: Int? = null,
    val fps: Int? = null,
    val colors: Int = 256,
    val loops: Int = 0,
    val dither: GifDither = GifDither.AUTOMATIC,
    val startMillis: Long? = null,
    val durationMillis: Long? = null,
    val keepSource: Boolean = false,
) {
    init {
        require(width == null || width in 16..8192)
        require(fps == null || fps in 1..100)
        require(colors in setOf(32, 64, 128, 256))
        require(loops in -1..65535)
        require(startMillis == null || startMillis >= 0)
        require(durationMillis == null || durationMillis > 0)
    }
}

@Serializable
data class DownloadOptions(
    val format: OutputFormat? = null,
    val quality: Quality = Quality.BEST,
    val nameTemplate: String = "{title}",
    val engine: EngineSettings = EngineSettings(),
    val encoder: AvcEncoder = AvcEncoder.AUTO,
    val streams: List<String> = emptyList(),
    val gif: GifOptions = GifOptions(),
    val mediaIndex: Int? = null,
    val mediaId: String? = null,
) {
    init {
        require(nameTemplate.length in 1..160 && NameTemplate.valid(nameTemplate))
        require(mediaIndex == null || mediaIndex > 0)
        require(streams.size <= 2 && streams.distinct().size == streams.size)
        require(streams.all { it.matches(Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}")) })
    }

    fun output(media: MediaItem): OutputFormat =
        format ?: if (media.type.kind == MediaKind.ANIMATED_GIF) OutputFormat.GIF else OutputFormat.SOURCE
}
