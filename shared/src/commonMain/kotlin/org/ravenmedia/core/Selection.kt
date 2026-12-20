// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.core

fun mp4Video(codec: String?): Boolean = codec?.lowercase()?.substringBefore('.') in
    setOf("avc1", "avc3", "h264", "h265", "hevc", "hev1", "hvc1", "av1", "av01", "mpeg4", "mp4v")

fun MediaItem.select(options: DownloadOptions): List<MediaStream> {
    if (options.mediaId != null && options.mediaId != id) throw RavenException(FailureCode.SELECTION)
    if (options.subtitle != null && options.subtitle !in subtitles) throw RavenException(FailureCode.SUBTITLE)
    if (options.image != (type.kind == MediaKind.IMAGE)) throw RavenException(FailureCode.SELECTION)
    if (options.image) return listOf(streams.singleOrNull() ?: throw RavenException(FailureCode.SELECTION))
    val streams = if (website != Website.DOUYIN) this.streams else this.streams.sortedWith(
        compareBy<MediaStream> { options.preferClean && it.watermark == Watermark.CLEAN }
            .thenBy { it.height }.thenBy { it.width }.thenBy { it.fps })
    val output = options.output(this)
    if (output.retired) throw RavenException(FailureCode.REMOVED)
    val manual = options.streams.map { selected ->
        streams.singleOrNull { it.id == selected } ?: throw RavenException(FailureCode.SELECTION)
    }
    val audio = streams.filter { it.videoCodec == "none" && it.audioCodec != null && it.audioCodec != "none" }
    val manualAudio = manual.firstOrNull { it in audio }
    if (output.audioOnly) {
        if (audio.isNotEmpty()) {
            if (website == Website.DOUYIN && manual.isNotEmpty() && manualAudio == null) throw RavenException(FailureCode.SELECTION)
            return listOf(manualAudio ?: audio.last())
        }
        val mixed = (manual.ifEmpty { streams }).lastOrNull { (it.audioCodec != null || website == Website.DOUYIN) && it.audioCodec != "none" && it.videoCodec != "none" }
            ?: throw RavenException(FailureCode.UNSUPPORTED)
        if (!options.allowMixed) throw RavenException(FailureCode.MIXED_AUDIO)
        return listOf(mixed)
    }
    if (manual.isNotEmpty() && manual.all { it in audio }) {
        if (output == OutputFormat.SOURCE) return listOf(manual.last())
        throw RavenException(FailureCode.SELECTION)
    }
    val limit = options.quality.maxHeight
    val videos = streams.filter { it.videoCodec != "none" && (limit == null || (it.height ?: Int.MAX_VALUE) <= limit) }
    val best = if (manual.isEmpty()) videos.lastOrNull() else manual.singleOrNull { it.videoCodec != "none" }
    if (best == null) {
        if (manual.isEmpty() && output == OutputFormat.SOURCE && streams.all { it.videoCodec == "none" } && audio.isNotEmpty())
            return listOf(audio.last())
        throw RavenException(FailureCode.UNSUPPORTED)
    }
    if (output == OutputFormat.GIF) return listOf(best)
    val compatible = if (manual.isEmpty() && best.height != null) videos.lastOrNull {
        (!options.preferClean || best.watermark != Watermark.CLEAN || it.watermark == Watermark.CLEAN) &&
            it.height == best.height && it.width == best.width && it.fps == best.fps && mp4Video(it.videoCodec) &&
            (it.audioCodec != "none" || best.audioCodec == "none" || audio.isNotEmpty())
    } else null
    val video = if (output != OutputFormat.MKV && !mp4Video(best.videoCodec)) compatible ?: best else best
    if (output == OutputFormat.MP4 && video.videoCodec != null && !mp4Video(video.videoCodec))
        throw RavenException(FailureCode.INCOMPATIBLE)
    val track = manualAudio ?: audio.lastOrNull()?.takeIf { video.audioCodec == "none" }
    return listOfNotNull(video, track)
}

fun DownloadOptions.previewFormat(media: MediaItem): OutputFormat {
    val output = output(media)
    if (output != OutputFormat.SOURCE) return output
    val stream = runCatching { media.select(this).first() }.getOrNull() ?: return output
    return when {
        stream.videoCodec == "none" -> OutputFormat.AAC
        stream.videoCodec == null -> OutputFormat.SOURCE
        mp4Video(stream.videoCodec) -> OutputFormat.MP4
        else -> OutputFormat.MKV
    }
}

fun MediaItem.choices(options: DownloadOptions): List<MediaStream> {
    val audio = streams.filter { it.videoCodec == "none" && it.audioCodec != null && it.audioCodec != "none" }
    return if (options.output(this).audioOnly && audio.isNotEmpty()) audio.reversed() else streams.reversed()
}

fun DownloadOptions.withStream(stream: MediaStream): DownloadOptions =
    (if (stream.videoCodec == "none" && format?.audioOnly != true) withFormat(OutputFormat.AAC) else this)
        .copy(streams = listOf(stream.id))

fun SubtitleTrack.description(strings: Strings) =
    language + " · " + ext.uppercase() + if (automatic) " · " + strings[Label.AUTO] else ""
