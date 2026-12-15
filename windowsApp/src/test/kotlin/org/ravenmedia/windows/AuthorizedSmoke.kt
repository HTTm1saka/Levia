// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.ravenmedia.core.*
import org.ravenmedia.local.*

/** Explicit, opt-in integration check. Input and media stay out of logs and build outputs. */
fun main() = runBlocking {
    val link = WebLinks.parse(readln()).single()
    val work = Files.createTempDirectory("raven-authorized")
    try {
        val tools = components(work)
        val pipeline = Pipeline(Files.createDirectory(work.resolve("work")), tools,
            WindowsFiles { work.resolve("published") }) { _, _ -> error("Expected a network input") }
        val media = pipeline.preview(link)
        println("Kind=${media.type.kind} evidence=${media.type.evidence} streams=${media.streams.size}")
        val state = TaskQueue(ProtectedTasks(WindowsTasks(work.resolve("queue.db")), WindowsProtection), pipeline, 1).use { queue ->
            queue.submit(link)
            withTimeout(300_000) {
                queue.states.first { it.single().stage in setOf(Stage.COMPLETED, Stage.FAILED) }.single()
            }
        }
        check(state.stage == Stage.COMPLETED) { "Failure: ${state.failure}" }
        val artifact = state.artifacts.single()
        if (link.website == Website.X) check(artifact.name.substringBefore('.') == state.spec.created.localFileBase)
        val probe = Ffmpeg(tools).probe(Path.of(artifact.location), true)
        if (media.type.kind == MediaKind.ANIMATED_GIF) {
            check(probe.container == "gif" && (probe.frames ?: 0) > 1)
        }
        println("Published and verified: $probe, bytes=${artifact.bytes}")
    } finally {
        work.toFile().deleteRecursively()
    }
    Unit
}
