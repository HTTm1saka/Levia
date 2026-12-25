// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.core

fun mp4Video(codec: String?): Boolean = codec?.lowercase()?.substringBefore('.') in
    setOf("avc1", "avc3", "h264", "h265", "hevc", "hev1", "hvc1", "av1", "av01", "mpeg4", "mp4v")

internal val MediaStream.shortSide: Int?
    get() = listOfNotNull(width, height).minOrNull()

private fun MediaStream.samePlayback(other: MediaStream) =
    playbackGroup != null && playbackGroup == other.playbackGroup && id != other.id &&
        watermark == Watermark.CLEAN && other.watermark == Watermark.CLEAN

private fun MediaStream.betterSound(streams: List<MediaStream>): MediaStream? {
    val rate = audioBps ?: return null
    val length = audioMillis ?: return null
    return streams.filter {
        samePlayback(it) && (it.audioBps ?: 0) > rate &&
            it.audioMillis != null && kotlin.math.abs(it.audioMillis - length) <= 80
    }.maxByOrNull { it.audioBps ?: 0 }
}

// X HLS audio renditions may omit CODECS. FFprobe verifies the downloaded audio before muxing.
private fun MediaItem.audioTracks() = streams.filter {
    it.videoCodec == "none" && it.audioCodec != "none" && (it.audioCodec != null || website == Website.X)
}

fun MediaItem.select(options: DownloadOptions): List<MediaStream> {
    if (options.mediaId != null && options.mediaId != id) throw RavenException(FailureCode.SELECTION)
    if (options.subtitle != null && options.subtitle !in subtitles) throw RavenException(FailureCode.SUBTITLE)
    if (options.image != (type.kind == MediaKind.IMAGE)) throw RavenException(FailureCode.SELECTION)
    if (options.image) return listOf(streams.singleOrNull() ?: throw RavenException(FailureCode.SELECTION))
    val streams = if (website != Website.DOUYIN) this.streams else this.streams.sortedWith(
        compareBy<MediaStream> { options.preferClean && it.watermark == Watermark.CLEAN }
            .thenBy { options.preferClean && it.watermark != Watermark.MARKED }
            .thenBy { it.shortSide }.thenBy { it.height }.thenBy { it.width }.thenBy { it.fps })
    val output = options.output(this)
    if (output.retired) throw RavenException(FailureCode.REMOVED)
    val manual = options.streams.map { selected ->
        streams.singleOrNull { it.id == selected } ?: throw RavenException(FailureCode.SELECTION)
    }
    val audio = audioTracks()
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
    // A pinned pair contains two complete renditions, ordered video first, audio second.
    if (website == Website.DOUYIN && manual.size == 2 && manual[0].samePlayback(manual[1]))
        return manual
    val limit = options.quality.maxHeight
    val videos = streams.filter {
        val resolution = if (website == Website.DOUYIN) it.shortSide else it.height
        it.videoCodec != "none" && (limit == null || (resolution ?: Int.MAX_VALUE) <= limit)
    }
    val xVideo = website == Website.X && type.kind != MediaKind.ANIMATED_GIF && output != OutputFormat.GIF
    val best = when {
        manual.isNotEmpty() -> manual.singleOrNull { it.videoCodec != "none" }
        // With no separate track, prefer a potentially muxed MP4 over a known silent variant.
        xVideo && audio.isEmpty() -> videos.lastOrNull { it.audioCodec != "none" } ?: videos.lastOrNull()
        else -> videos.lastOrNull()
    }
    if (best == null) {
        if (manual.isEmpty() && output == OutputFormat.SOURCE && streams.all { it.videoCodec == "none" } && audio.isNotEmpty())
            return listOf(audio.last())
        throw RavenException(FailureCode.UNSUPPORTED)
    }
    if (output == OutputFormat.GIF) return listOf(best)
    val compatible = if (manual.isEmpty() && best.height != null) videos.lastOrNull {
        (!options.preferClean || website != Website.DOUYIN || it.watermark == best.watermark) &&
            it.height == best.height && it.width == best.width && it.fps == best.fps && mp4Video(it.videoCodec) &&
            (it.audioCodec != "none" || best.audioCodec == "none" || audio.isNotEmpty())
    } else null
    val video = if (output != OutputFormat.MKV && !mp4Video(best.videoCodec)) compatible ?: best else best
    if (output == OutputFormat.MP4 && video.videoCodec != null && !mp4Video(video.videoCodec))
        throw RavenException(FailureCode.INCOMPATIBLE)
    if (website == Website.DOUYIN && manual.isEmpty() && options.quality == Quality.BEST &&
        options.preferClean && video.watermark == Watermark.CLEAN) {
        video.betterSound(streams)?.let { return listOf(video, it) }
    }
    val track = manualAudio ?: audio.lastOrNull()?.takeIf {
        video.audioCodec == "none" || (xVideo && video.audioCodec == null)
    }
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
    val audio = audioTracks()
    return if (options.output(this).audioOnly && audio.isNotEmpty()) audio.reversed() else streams.reversed()
}

fun DownloadOptions.withStream(stream: MediaStream): DownloadOptions =
    (if (stream.videoCodec == "none" && format?.audioOnly != true) withFormat(OutputFormat.AAC) else this)
        .copy(streams = listOf(stream.id))

fun SubtitleTrack.description(strings: Strings) =
    language + " · " + ext.uppercase() + if (automatic) " · " + strings[Label.AUTO] else ""
