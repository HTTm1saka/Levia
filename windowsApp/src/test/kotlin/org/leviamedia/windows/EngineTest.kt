// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.leviamedia.core.*
import org.leviamedia.local.*

class EngineTest {
    @Test
    fun transcodeActualAudioAndVideo() = runBlocking {
        val work = Files.createTempDirectory("levia-codecs")
        try {
            val tools = components(work)
            val input = work.resolve("source.mp4")
            sample(input, "sound.mp4")
            val processor = Ffmpeg(tools)
            val sound = processor.render(listOf(input), work.resolve("sound.m4a"), OutputFormat.AAC, AudioSettings())
            val video = work.resolve("video.mp4")
            sample(video, "silent.mp4")
            for (format in listOf(OutputFormat.MP4, OutputFormat.MKV)) {
                val merged = processor.render(listOf(video, sound), work.resolve("mux.${format.suffix}"), format, AudioSettings())
                val mergedInfo = processor.probe(merged, true)
                assertEquals(format.suffix, mergedInfo.extension)
                assertEquals("aac", mergedInfo.audio)
                assertEquals("h264", mergedInfo.video)
                assertEquals(24, mergedInfo.frames?.toInt())
            }
            assertEquals(sound, processor.render(listOf(sound), work.resolve("copy.m4a"), OutputFormat.AAC, AudioSettings(aac = 64)))
            for (format in outputs - OutputFormat.GIF) {
                val target = work.resolve("out.${format.suffix}")
                val output = processor.render(listOf(input), target, format, AudioSettings())
                val result = processor.probe(output, true)
                assertEquals(format.suffix, result.extension, format.name)
                if (format.audioOnly) {
                    assertEquals(null, result.video)
                    assertTrue(result.duration!! > 0.8)
                } else {
                    assertEquals("h264", result.video)
                    assertEquals("aac", result.audio)
                    assertEquals(12L, result.frames)
                }
            }
        } finally {
            work.toFile().deleteRecursively()
        }
        Unit
    }

    @Test
    fun localHttpDownloadAndPaletteConversion() = runBlocking {
        val work = Files.createTempDirectory("levia-media")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        try {
            val tools = components(work)
            assertEquals("2026.12.12", YtDlp(tools).version(work))
            val video = work.resolve("original.mp4")
            sample(video, "silent.mp4")
            server.createContext("/sample.mp4") { request ->
                request.responseHeaders.add("Content-Type", "video/mp4")
                request.sendResponseHeaders(200, Files.size(video))
                request.responseBody.use { Files.copy(video, it) }
            }
            server.start()
            val origin = "http://127.0.0.1:${server.address.port}"
            val fixture = Path.of(System.getProperty("levia.tools")).parent.resolve("fixtures/loopback_engine.py")
            val engine = YtDlp(tools.copy(
                bridge = fixture,
                processes = windowsProcesses(mapOf(
                    "SystemRoot" to System.getenv("SystemRoot"),
                    "LEVIA_TEST_ENGINE" to work.toString(),
                    "LEVIA_TEST_ORIGIN" to origin,
                )),
            ))
            val link = SourceLink("$origin/sample.mp4", Website.OTHER)
            val media = engine.resolve(link, work)
            val downloaded = engine.download(link, work.resolve("data"), media.streams.single(), null, media.id) {}
            assertEquals(-1L, Files.mismatch(video, downloaded))
            val single = engine.acquire(link, work, null, { listOf(it.streams.single()) }) {}.single()
            assertEquals(-1L, Files.mismatch(video, single))
            val processor = Ffmpeg(tools)
            val gif = work.resolve("result.gif")
            processor.gif(downloaded, gif, GifOptions())
            val result = processor.probe(gif, true)
            assertEquals("gif", result.container)
            assertEquals(24L, result.frames)
            assertEquals(192, result.width)
            assertTrue(result.duration!! in 1.9..2.1)
            processor.gif(downloaded, gif, GifOptions(width = 96, fps = 5))
            assertEquals(10L, processor.probe(gif, true).frames)
            val attempts = mutableListOf<GifReport>()
            processor.gif(downloaded, gif, GifOptions(sizeLimitMb = 1), attempts::add)
            assertEquals(listOf(Files.size(gif)), attempts.last().sizes)
            assertEquals(24L, processor.probe(gif, true).frames)
            assertTrue(Files.size(gif) <= 1_000_000)
        } finally {
            server.stop(0)
            work.toFile().deleteRecursively()
        }
        Unit
    }
}

internal fun sample(path: Path, name: String) {
    Files.copy(Path.of(System.getProperty("levia.tools")).parent.resolve("fixtures/media/$name"), path)
}
