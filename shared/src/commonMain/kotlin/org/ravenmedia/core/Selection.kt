// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.core

fun MediaItem.select(options: DownloadOptions): List<MediaStream> {
    if (options.mediaId != null && options.mediaId != id) throw RavenException(FailureCode.SELECTION)
    if (options.streams.isNotEmpty()) {
        return options.streams.map { selected ->
            streams.singleOrNull { it.id == selected } ?: throw RavenException(FailureCode.SELECTION)
        }
    }
    val height = options.quality.maxHeight
    val video = streams.indexOfLast { it.videoCodec != "none" && (height == null || (it.height ?: Int.MAX_VALUE) <= height) }
    val audio = streams.indexOfLast { it.audioCodec != "none" && it.videoCodec == "none" }
    if (options.quality == Quality.AUDIO) {
        if (audio < 0) throw RavenException(FailureCode.UNSUPPORTED)
        return listOf(streams[audio])
    }
    if (video < 0 && height != null) throw RavenException(FailureCode.UNSUPPORTED)
    if (video < 0 && audio < 0) throw RavenException(FailureCode.UNAVAILABLE)
    if ((video < 0 || options.output(this).audioOnly) && audio >= 0) return listOf(streams[audio])
    val best = streams[video]
    return if (best.audioCodec == "none" && audio >= 0 && options.output(this) !in setOf(OutputFormat.GIF, OutputFormat.APNG, OutputFormat.WEBP)) {
        listOf(best, streams[audio])
    } else listOf(best)
}
