// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.ravenmedia.core.*
import org.ravenmedia.local.*

class StorageTest {
    @Test fun taskbarOnlyShowsKnownProgressForOneTransfer() {
        val task = TaskState(TaskSpec(java.util.UUID.randomUUID().toString(), SourceLink("clip.mp4", Website.LOCAL),
            TaskCreation(0, "UTC", "197001010000"), DownloadOptions()), Stage.DOWNLOADING, Progress(125, 500))
        assertEquals(25, listOf(task).shellProgress().value)
        assertEquals(java.awt.Taskbar.State.OFF, listOf(task.copy(stage = Stage.COMPLETED)).shellProgress().state)
        for (tasks in listOf(listOf(task, task), listOf(task.copy(stage = Stage.CONVERTING)),
            listOf(task.copy(progress = Progress(125))))) {
            assertEquals(java.awt.Taskbar.State.INDETERMINATE, tasks.shellProgress().state)
            assertNull(tasks.shellProgress().value)
        }
    }

    @Test fun pauseCancelAndRecoverInterruptedCopies() = runBlocking {
        val root = Files.createTempDirectory("raven-interruption")
        try {
            val original = Files.writeString(root.resolve("input"), "synthetic private source")
            val tools = components(root)
            val work = root.resolve("work")
            val started = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.UNLIMITED)
            val pipeline = Pipeline(work, tools, WindowsFiles { root.resolve("out") }) { _, to ->
                Files.copy(original, to)
                started.send(Unit)
                awaitCancellation()
            }
            fun queue() = TaskQueue(ProtectedTasks(WindowsTasks(root.resolve("state.db")), WindowsProtection), pipeline, 1)
            val link = SourceLink(original.toString(), Website.LOCAL)
            val interrupted = queue().use { queue ->
                val active = queue.submit(link)
                withTimeout(10000) { started.receive() }
                val waiting = queue.submit(link)
                assertEquals(Stage.QUEUED, queue.states.value.first().stage)
                queue.stop(waiting, true)
                assertEquals(Stage.CANCELED, queue.states.value.first().stage)
                queue.stop(active, false)
                assertEquals(Stage.PAUSED, queue.states.value.last().stage)
                assertTrue(Files.exists(work.resolve(active).resolve("copy.part")))
                queue.retry(active)
                withTimeout(10000) { started.receive() }
                active
            }
            queue().use { queue ->
                val recovered = queue.states.value.single { it.spec.id == interrupted }
                assertEquals(Stage.PAUSED, recovered.stage)
                assertEquals(FailureCode.INTERRUPTED, recovered.failure)
                assertEquals(1, recovered.attempt)
                queue.stop(interrupted, true)
                assertFalse(Files.exists(work.resolve(interrupted)))
                assertTrue(queue.states.value.all { it.stage == Stage.CANCELED })
            }
            assertEquals("synthetic private source", Files.readString(original))
            assertFalse(Files.exists(root.resolve("out")))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test fun resumeAfterPublicationFailure() = verifyResume(false)
    @Test fun damagedCheckpointCannotBePublished() = verifyResume(true)

    private fun verifyResume(tamper: Boolean) = runBlocking {
        val root = Files.createTempDirectory("raven-resume")
        try {
            val tools = components(root)
            val original = root.resolve("source.mp4")
            assertEquals(0, tools.processes.execute(tools.ffmpeg, listOf("-f", "lavfi", "-i",
                "testsrc2=size=128x72:duration=1:rate=10", original.toString()), root, 30000) {})
            val work = root.resolve("work")
            val destination = Files.writeString(root.resolve("blocked"), "file instead of folder")
            fun queue(): TaskQueue {
                val pipeline = Pipeline(work, tools, WindowsFiles { destination }) { token, to ->
                    Files.copy(java.nio.file.Path.of(token), to)
                }
                return TaskQueue(ProtectedTasks(WindowsTasks(root.resolve("queue.db")), WindowsProtection), pipeline, 1)
            }
            suspend fun TaskQueue.terminal() = withTimeout(30000) {
                states.first { it.single().stage in setOf(Stage.COMPLETED, Stage.FAILED) }.single()
            }
            val failed = queue().use {
                it.submit(SourceLink(original.toString(), Website.LOCAL), DownloadOptions(format = OutputFormat.GIF))
                it.terminal()
            }
            assertEquals(FailureCode.STORAGE, failed.failure)
            val source = work.resolve(failed.spec.id).resolve(assertNotNull(failed.checkpoint).streams.single().relativeName)
            assertEquals(-1L, Files.mismatch(original, source))
            Files.move(original, root.resolve("moved.mp4"))
            Files.delete(destination)
            Files.createDirectory(destination)
            if (tamper) {
                val data = Files.readAllBytes(source)
                data[0] = (data[0].toInt() xor 1).toByte()
                Files.write(source, data)
            }
            val retried = queue().use {
                it.retry(failed.spec.id)
                it.terminal()
            }
            assertNull(retried.checkpoint)
            assertEquals(failed.spec.created, retried.spec.created)
            assertEquals(1, retried.attempt)
            if (tamper) {
                assertEquals(FailureCode.VERIFICATION, retried.failure)
                assertTrue(Files.list(destination).use { it.count() == 0L })
            } else {
                assertEquals(Stage.COMPLETED, retried.stage)
                assertEquals(10L, Ffmpeg(tools).probe(destination.resolve("source.gif"), true).frames)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun concurrentPublicationsPreserveExistingFiles() = runBlocking {
        val work = Files.createTempDirectory("raven-storage")
        try {
            val storage = WindowsFiles { work }
            val source = Files.writeString(work.resolve("input"), "new")
            val existing = Files.writeString(work.resolve("202612132323.gif"), "original")
            val names = List(12) {
                async(Dispatchers.IO) { storage.publish(source, "202612132323", "gif").name }
            }.awaitAll()
            assertEquals(12, names.toSet().size)
            assertTrue("202612132323_01.gif" in names)
            assertTrue("202612132323_12.gif" in names)
            assertEquals("original", Files.readString(existing))
            names.forEach { assertEquals("new", Files.readString(work.resolve(it))) }
        } finally {
            work.toFile().deleteRecursively()
        }
    }

    @Test
    fun localConversionPersistsHistoryAcrossReopenAndLeavesUserFilesAlone() = runBlocking {
        val work = Files.createTempDirectory("raven-history")
        try {
            val tools = components(work)
            val input = work.resolve("video.mp4")
            assertEquals(0, tools.processes.execute(tools.ffmpeg, listOf("-f", "lavfi", "-i",
                "testsrc2=size=128x72:duration=1:rate=10", input.toString()), work, 30000) {})
            val output = Files.createDirectory(work.resolve("saved"))
            val pipeline = Pipeline(work.resolve("work"), tools, WindowsFiles { output }) { from, to ->
                Files.copy(java.nio.file.Path.of(from), to, StandardCopyOption.REPLACE_EXISTING)
            }
            fun queue() = TaskQueue(ProtectedTasks(WindowsTasks(work.resolve("state.db")), WindowsProtection), pipeline, 2,
                DeviceClock(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)) { ZoneOffset.UTC })
            val state = queue().use { queue ->
                queue.submit(SourceLink(input.toString(), Website.LOCAL), DownloadOptions(format = OutputFormat.GIF))
                withTimeout(30000) {
                    queue.states.first { it.firstOrNull()?.stage in setOf(Stage.COMPLETED, Stage.FAILED) }.single()
                }
            }
            assertEquals(Stage.COMPLETED, state.stage, state.failure?.name)
            WindowsTasks(work.resolve("state.db")).use {
                val raw = it.load().single()
                assertTrue(raw.startsWith("v1:"))
                assertFalse(raw.contains("video.mp4"))
            }
            assertEquals("video.gif", state.artifacts.single().name)
            queue().use {
                assertEquals(state, it.states.value.single())
                assertEquals(Stage.COMPLETED, state.events.last().stage)
                it.clearEvents()
                assertTrue(it.states.value.single().events.isEmpty())
            }
            queue().use {
                assertTrue(it.states.value.single().events.isEmpty())
                it.forget(state.spec.id)
                assertTrue(it.states.value.isEmpty())
            }
            assertTrue(Files.exists(input))
            val saved = output.resolve("video.gif")
            assertTrue(Files.exists(saved))
            assertEquals(FileCheck.VERIFIED, pipeline.verify(state.artifacts))
            assertEquals(FileCheck.SIZE_ONLY, pipeline.verify(state.artifacts.map { it.copy(sha256 = null) }))
            val data = Files.readAllBytes(saved)
            data[data.lastIndex] = (data.last().toInt() xor 1).toByte()
            Files.write(saved, data)
            assertEquals(FileCheck.CHANGED, pipeline.verify(state.artifacts))
            Files.delete(saved)
            assertEquals(FileCheck.MISSING, pipeline.verify(state.artifacts))
        } finally {
            work.toFile().deleteRecursively()
        }
    }
}
