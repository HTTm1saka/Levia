// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoreTest {
    private val task = TaskSpec(
        id = "12345678-aaaa-bbbb-cccc-123456789abc",
        source = SourceLink("https://x.com/user/status/123", Website.X),
        created = TaskCreation(0, "Asia/Taipei", "197001010800"),
        options = DownloadOptions(),
    )

    @Test
    fun biliPrefersActualResolutionThenFrameRateAndHonorsLimits() {
        val audio = MediaStream("audio", "m4a", "none", "aac", null, null, null, null, null)
        val hd = MediaStream("80", "mp4", "avc1", "none", 1920, 1080, 30.0, null, null)
        val fast = hd.copy(id = "116", fps = 60.0)
        val uhd = hd.copy(id = "120", videoCodec = "hev1", width = 3840, height = 2160)
        val eightK = uhd.copy(id = "127", width = 7680, height = 4320)
        val media = MediaItem("fixture", null, MediaType(MediaKind.VIDEO), null,
            listOf(audio, uhd, fast, hd), website = Website.BILIBILI)
        val best = Website.BILIBILI.defaultPreset().snapshot()
        assertEquals(listOf(uhd, audio), media.select(best))
        assertEquals(uhd, media.choices(best).first())
        assertEquals(listOf(fast, audio), media.select(best.withQuality(Quality.BALANCED)))
        assertEquals(listOf(hd, audio), media.select(best.withStream(hd)))
        assertEquals(listOf(eightK, audio), media.copy(streams = listOf(eightK) + media.streams).select(best))
        assertEquals(listOf(hd, audio), media.copy(streams = listOf(audio, hd)).select(best))
    }

    @Test
    fun queueShowsTheTransferAheadOfNewerWaitingRows() {
        val waiting = TaskState(task)
        val downloading = waiting.copy(stage = Stage.DOWNLOADING, progress = Progress(125, 500))
        val saving = downloading.copy(stage = Stage.FINALIZING)
        val history = listOf(Stage.COMPLETED, Stage.PAUSED, Stage.FAILED, Stage.CANCELED).map { waiting.copy(stage = it) }
        assertNull(history.queueActivity())
        assertEquals(QueueActivity(Stage.QUEUED, null, false), listOf(waiting).queueActivity())
        assertEquals(QueueActivity(Stage.FINALIZING, null, true), listOf(waiting, saving).queueActivity())
        assertEquals(QueueActivity(Stage.DOWNLOADING, 25, true), listOf(waiting, saving, downloading).queueActivity())
        assertEquals(QueueActivity(Stage.DOWNLOADING, 25, false), (history + downloading).queueActivity())
        assertEquals(QueueActivity(Stage.DOWNLOADING, null, false),
            listOf(downloading.copy(progress = Progress(125))).queueActivity())
    }

    @Test
    fun xNameIgnoresTitleAndRemainsStableAcrossRetries() {
        val name = OutputNames.base(task, ("正文 🎥..\\\n").repeat(400))
        assertEquals("197001010800.gif", OutputNames.candidate(name, "gif", 0))
        assertEquals("197001010800_01.gif", OutputNames.candidate(name, "GIF", 1))
        assertEquals("197001010800_100.mp4", OutputNames.candidate(name, "mp4", 100))
    }

    @Test
    fun outputNamesPreserveUnicodeAndSuffixWithinTheLimit() {
        assertEquals("_CON.txt", OutputNames.candidate(".. CON .", "txt", 0))
        val result = OutputNames.candidate("🎥".repeat(200), "webm", 100)
        assertTrue(result.encodeToByteArray().size <= 180)
        assertTrue(result.endsWith("_100.webm"))
        assertTrue('\uFFFD' !in result)
        assertFailsWith<IllegalArgumentException> { OutputNames.candidate("ok", "../../bad", 0) }
    }

    @Test
    fun onlyPositiveGifEvidenceChangesTheAutomaticOutput() {
        fun media(type: String?) = MediaItem("1", null, MediaType.fromXEntity(type), 1.0, emptyList())
        assertEquals(OutputFormat.GIF, task.options.output(media("animated_gif")))
        assertEquals(OutputFormat.SOURCE, task.options.output(media("video")))
        assertEquals(OutputFormat.SOURCE, task.options.output(media(null)))
        assertEquals(OutputFormat.SOURCE, DownloadOptions(format = OutputFormat.SOURCE).output(media("animated_gif")))
    }

    @Test
    fun restrictedTemplatesNeverOverrideXAndNeverTraverse() {
        val media = MediaItem("1", "title", MediaType(MediaKind.VIDEO), 5.0, emptyList())
        val configured = task.copy(options = SitePreset(nameTemplate = "{title} {id}").snapshot())
        assertEquals(task.created.localFileBase, NameTemplate.render(configured, media, null))
        val normal = configured.copy(source = SourceLink("https://youtu.be/example", Website.YOUTUBE))
        assertEquals("title 1", NameTemplate.render(normal, media, null))
        assertFailsWith<IllegalArgumentException> { SitePreset(nameTemplate = "../{title}") }
        assertFailsWith<IllegalArgumentException> { SitePreset(nameTemplate = "{password}") }
    }

    @Test
    fun explicitQualityCannotSilentlySwitchToAnotherStream() {
        val video = MediaStream("v", "mp4", "avc1", "none", 1920, 1080, 60.0, null, null)
        val audio = video.copy(id = "a", videoCodec = "none", audioCodec = "aac", height = null)
        val media = MediaItem("1", "movie", MediaType(MediaKind.VIDEO), 1.0, listOf(audio, video))
        assertEquals(listOf(video, audio), media.select(DownloadOptions()))
        assertEquals(listOf(audio), media.select(DownloadOptions(quality = Quality.AUDIO)))
        assertFailsWith<LeviaException> { media.select(DownloadOptions(quality = Quality.COMPACT)) }
        assertFailsWith<LeviaException> { media.select(DownloadOptions(streams = listOf("missing"))) }
    }

    @Test
    fun incompleteMetricsStayIndeterminate() {
        assertNull(Progress(bytes = 100).fraction)
        assertNull(Progress(bytes = 100, totalBytes = 99).fraction)
        assertEquals(0.5f, Progress(bytes = 100, totalBytes = 200).fraction)
    }

    @Test fun audioAndContainerPolicy() {
        val mux = MediaStream("mux", "mp4", "vp9", "opus", 1920, 1080, 30.0, null, null)
        val sound = mux.copy(id = "audio", videoCodec = "none")
        val compatible = mux.copy(id = "avc", videoCodec = "avc1.640028")
        val item = MediaItem("1", "movie", MediaType(MediaKind.VIDEO), 1.0, listOf(sound, compatible, mux))
        for (format in outputs.filter { it.audioOnly }) {
            val options = SitePreset(format = format).snapshot().copy(streams = listOf("mux"))
            assertEquals(listOf(sound), item.select(options))
            val mixed = item.copy(streams = listOf(mux))
            assertEquals(FailureCode.MIXED_AUDIO, assertFailsWith<LeviaException> { mixed.select(options) }.code)
            assertEquals(listOf(mux), mixed.select(options.copy(allowMixed = true)))
        }
        assertEquals(OutputFormat.AAC, DownloadOptions(quality = Quality.AUDIO).output(item))
        val mp4 = DownloadOptions(format = OutputFormat.MP4)
        assertEquals(listOf(compatible), item.select(mp4))
        assertEquals(listOf(compatible), item.select(DownloadOptions()))
        val other = item.copy(streams = listOf(compatible.copy(height = 720), mux))
        assertEquals(OutputFormat.MKV, DownloadOptions().previewFormat(other))
        assertEquals(FailureCode.INCOMPATIBLE, assertFailsWith<LeviaException> { other.select(mp4) }.code)
        assertEquals(listOf(mux), other.select(DownloadOptions(format = OutputFormat.MKV)))
        assertFailsWith<LeviaException> { item.select(mp4.copy(streams = listOf("mux"))) }
    }
}
