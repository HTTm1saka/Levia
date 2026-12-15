// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.ravenmedia.core.*
import org.ravenmedia.local.*

class EngineTest {
    @Test
    fun transcodeActualAudioAndVideo() = runBlocking {
        val work = Files.createTempDirectory("raven-codecs")
        try {
            val tools = components(work)
            val input = work.resolve("source.mp4")
            val code = tools.processes.execute(tools.ffmpeg, listOf("-v", "error", "-f", "lavfi", "-i",
                "testsrc2=size=320x240:rate=12:duration=1", "-f", "lavfi", "-i", "sine=duration=1",
                "-c:v", "libx264", "-c:a", "aac", input.toString()), work, 30_000) {}
            assertEquals(0, code)
            val processor = Ffmpeg(tools)
            assertTrue(AvcEncoder.CPU in processor.availableEncoders(work))
            for (format in OutputFormat.entries - setOf(OutputFormat.GIF, OutputFormat.SOURCE)) {
                val output = work.resolve("out.${format.suffix}")
                val options = DownloadOptions(format = format, encoder = AvcEncoder.CPU)
                processor.convert(listOf(input), output, options)
                assertEquals(format.suffix, processor.extension(output), format.name)
                val result = processor.probe(output, true)
                if (format.audioOnly) assertTrue(result.duration!! > 0.8) else assertEquals(12L, result.frames)
            }
        } finally {
            work.toFile().deleteRecursively()
        }
        Unit
    }

    @Test
    fun localHttpDownloadAndPaletteConversion() = runBlocking {
        val work = Files.createTempDirectory("raven-media")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        try {
            val tools = components(work)
            assertEquals("2026.12.12", YtDlp(tools).version(work))
            val video = work.resolve("original.mp4")
            val output = StringBuilder()
            assertEquals(0, tools.processes.execute(tools.ffmpeg, listOf(
                "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i",
                "testsrc2=size=192x128:rate=12:duration=2", "-c:v", "libx264", video.toString()
            ), work, 30000) { output.appendLine(it) }, output.toString())
            server.createContext("/sample.mp4") { request ->
                request.responseHeaders.add("Content-Type", "video/mp4")
                request.sendResponseHeaders(200, Files.size(video))
                request.responseBody.use { Files.copy(video, it) }
            }
            server.start()
            val origin = "http://127.0.0.1:${server.address.port}"
            val fixture = Path.of(System.getProperty("raven.tools")).parent.resolve("fixtures/loopback_engine.py")
            val engine = YtDlp(tools.copy(
                bridge = fixture,
                processes = windowsProcesses(mapOf(
                    "SystemRoot" to System.getenv("SystemRoot"),
                    "RAVEN_TEST_ENGINE" to work.toString(),
                    "RAVEN_TEST_ORIGIN" to origin,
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
            processor.gif(downloaded, gif, GifOptions(width = 96, fps = 5, colors = 64, loops = 2))
            assertEquals(10L, processor.probe(gif, true).frames)
        } finally {
            server.stop(0)
            work.toFile().deleteRecursively()
        }
        Unit
    }
}
