// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import org.ravenmedia.core.*
import kotlin.test.*

class XAudioTest {
    private val audio = MediaStream("hls-Audio-128000", "mp4", "none", null, null, null, null, null, null)
    private val video = MediaStream("hls-1080", "mp4", "avc1", "none", 1920, 1080, null, null, null)
    private val item = MediaItem("1", null, MediaType(MediaKind.VIDEO), null, listOf(audio, video), website = Website.X)

    @Test fun incompleteCodecMetadata() {
        for (picture in listOf(video, video.copy(audioCodec = null))) {
            val media = item.copy(streams = listOf(audio, picture))
            assertEquals(listOf(picture, audio), media.select(DownloadOptions()))
            assertEquals(listOf(picture, audio), media.select(DownloadOptions(streams = listOf(video.id, audio.id))))
            assertEquals(listOf(picture), media.select(DownloadOptions(format = OutputFormat.GIF)))
        }
        val mixed = video.copy(audioCodec = "aac")
        assertEquals(listOf(mixed), item.copy(streams = listOf(audio, mixed)).select(DownloadOptions()))
        assertEquals(listOf(video), item.copy(website = Website.BILIBILI).select(DownloadOptions()))
    }

    @Test fun noSeparateAudio() {
        val direct = video.copy(id = "http-720", height = 720, audioCodec = null, videoCodec = null)
        val media = item.copy(streams = listOf(direct, video))
        assertEquals(listOf(direct), media.select(DownloadOptions()))
        assertEquals(listOf(video), media.select(DownloadOptions(streams = listOf(video.id))))
        assertEquals(listOf(video), item.copy(streams = listOf(video)).select(DownloadOptions()))
    }
}
