// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.local

import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import org.leviamedia.core.*

// Standalone JVM tests with full FFmpeg and generated samples. See docs/GIF_VALIDATION.md.
class GifIntegration {
    private val samples = Path.of(System.getProperty("gif.samples")).toAbsolutePath()
    private val tools = LocalComponents(samples, samples, null, null, Path.of(System.getProperty("gif.ffmpeg")),
        Path.of(System.getProperty("gif.ffprobe")), samples, LocalProcesses(emptyMap()))

    @Test fun matrix() = runBlocking {
        val processor = Ffmpeg(tools)
        val root = Files.createTempDirectory("gif-matrix")
        try {
            for (name in listOf("static", "motion", "small", "portrait", "vfr", "high")) {
                val input = samples.resolve("$name.mp4")
                val output = root.resolve("$name.gif")
                val logs = mutableListOf<GifReport>()
                val options = GifOptions(sizeLimitMb = 1, fps = if (name == "vfr") 10 else null)
                processor.gif(input, output, options, logs::add)
                val report = logs.last()
                assertTrue(Files.size(output) in 1..1_000_000L, name)
                assertEquals(Files.size(output), report.bytes)
                assertTrue(report.sizes.size in 1..5)
                if (name == "small") assertEquals(GifParams(96, null, 256), report.params)
                if (name == "motion") assertTrue(report.sizes.first() > 1_000_000)
                if (name == "vfr") assertTrue(processor.probe(output, true).frames!! <= 40)
                println("$name $report")
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test fun cancelDuringRefinement() = runBlocking {
        val root = Files.createTempDirectory("gif-cancel")
        try {
            val output = root.resolve("result.gif")
            assertFailsWith<CancellationException> {
                Ffmpeg(tools).gif(samples.resolve("noise.mp4"), output, GifOptions(sizeLimitMb = 1)) {
                    if (it.sizes.size == 1 && it.bytes == null) throw CancellationException()
                }
            }
            assertEquals(0L, Files.list(root).use { it.count() })
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test fun concurrentEncodesAndStorageFailure() = runBlocking {
        val root = Files.createTempDirectory("gif-capacity")
        try {
            val busy = java.util.concurrent.atomic.AtomicBoolean(false)
            val publisher = object : Publisher {
                override fun open(artifact: Artifact) = error("No saved artifact")
                override suspend fun publish(file: Path, base: String, extension: String): Artifact {
                    throw java.io.IOException("No space left on device")
                }
            }
            val pipeline = Pipeline(root, tools, publisher)
            val tasks = List(2) {
                val spec = TaskSpec(UUID.randomUUID().toString(), SourceLink("https://example.org/mock", Website.OTHER),
                    DeviceClock().now(), DownloadOptions(format = OutputFormat.GIF, gif = GifOptions(sizeLimitMb = 1)))
                val input = Files.createDirectories(root.resolve(spec.id).resolve("stream-0-v")).resolve("raw.mp4")
                Files.copy(samples.resolve("small.mp4"), input)
                val stream = CachedStream("stream-0-v/raw.mp4", Files.size(input), Files.newInputStream(input).use { it.sha256() })
                val checkpoint = SourceCheckpoint(listOf(stream), "sample", OutputFormat.GIF)
                async(Dispatchers.IO) {
                    var entered = false
                    assertFailsWith<java.io.IOException> {
                        pipeline.run(spec, checkpoint, emptyList(), { fail("Unexpected publication") }, { _, _, progress ->
                            val report = progress?.gif
                            if (report != null && !entered) {
                                entered = true
                                assertTrue(busy.compareAndSet(false, true))
                            }
                            if (report?.bytes != null) busy.set(false)
                        }) { fail("Unexpected checkpoint change") }
                    }
                    assertTrue(entered)
                    assertTrue(Files.exists(input))
                }
            }
            tasks.awaitAll()
            assertFalse(busy.get())
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test fun retry() = runBlocking {
        val root = Files.createTempDirectory("gif-retry")
        try {
            val id = UUID.randomUUID().toString()
            val spec = TaskSpec(id, SourceLink("https://example.org/mock", Website.OTHER), DeviceClock().now(),
                DownloadOptions(format = OutputFormat.GIF, gif = GifOptions(sizeLimitMb = 1)))
            val source = Files.createDirectories(root.resolve(id).resolve("stream-0-v")).resolve("raw.mp4")
            Files.copy(samples.resolve("noise.mp4"), source)
            val stream = CachedStream("stream-0-v/raw.mp4", Files.size(source), Files.newInputStream(source).use { it.sha256() })
            val state = TaskState(spec, Stage.PAUSED, checkpoint = SourceCheckpoint(listOf(stream), "sample", OutputFormat.GIF))
            val db = object : TaskTable {
                var row = Json.encodeToString(state)
                override fun load() = listOf(row)
                override fun save(id: String, data: String) { row = data }
                override fun saveAll(records: Map<String, String>) {
                    require(records.keys.all { it == id })
                    records[id]?.let { row = it }
                }
                override fun remove(id: String) {}
                override fun close() {}
            }
            val publisher = object : Publisher {
                override fun open(artifact: Artifact) = Files.newInputStream(Path.of(artifact.location))
                override suspend fun publish(file: Path, base: String, extension: String): Artifact {
                    val result = Files.copy(file, root.resolve("$base.$extension"))
                    return Artifact(result.fileName.toString(), result.toString(), Files.size(result))
                }
            }
            fun queue() = TaskQueue(db, Pipeline(root, tools, publisher), 1)
            suspend fun TaskQueue.terminal() = withTimeout(60000) {
                states.first { it.single().stage in setOf(Stage.FAILED, Stage.COMPLETED) }.single()
            }
            queue().use {
                it.retry(id)
                val failure = it.terminal()
                assertEquals(FailureCode.GIF_LIMIT, failure.failure)
                assertTrue(Files.exists(source))
                assertTrue(failure.artifacts.isEmpty())
            }
            queue().use {
                it.retry(id, gif = GifOptions(sizeLimitMb = 5))
                val result = it.terminal()
                assertEquals(Stage.COMPLETED, result.stage)
                assertEquals(result.artifacts.single().bytes, result.gifReport?.bytes)
            }
            assertFalse(Files.exists(source))
        } finally { root.toFile().deleteRecursively() }
    }
}
