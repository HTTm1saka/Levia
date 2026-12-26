// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.leviamedia.core.*
import org.leviamedia.local.*

class StorageTest {
    // Test-only extractor process. Exercises real selection IPC, cancellation, storage and FFmpeg.
    private fun fixture(root: Path, source: Path, wait: Boolean = false, mixed: Boolean = false): LocalComponents {
        val script = Files.writeString(root.resolve("fixture.py"), """
            import json, os, sys, shutil, time
            from pathlib import Path
            sys.stdin.readline()
            track = {"format_id":"v", "vcodec":"h264", "acodec":os.environ["AUDIO"], "ext":"mp4"}
            print("LEVIA_SELECT:" + json.dumps({"id":"id","title":os.environ["TITLE"],"formats":[track],
                "subtitles":[{"language":"en","ext":"vtt","automatic":False} ]}), flush=True)
            choice = json.loads(sys.stdin.readline())
            if isinstance(choice, dict):
                assert choice["subtitle"]["ext"] == "vtt"
                Path("subtitle.vtt").write_text("WEBVTT\n\n00:00:00.000 --> 00:00:00.500\nHello")
                choice = choice["streams"]
            assert choice == ["v"]
            Path("requested").touch()
            dest = Path("stream-0-v")
            dest.mkdir(exist_ok=True)
            shutil.copyfile(os.environ["SOURCE"], dest / "raw.mp4")
            if os.environ["WAIT"] == "true":
                Path("copy.part").touch()
                time.sleep(60)
            print('LEVIA:["downloaded", true]')
        """.trimIndent())
        return components(root).copy(bridge = script, processes = windowsProcesses(mapOf(
            "SystemRoot" to System.getenv("SystemRoot"), "SOURCE" to source.toString(),
            "AUDIO" to if (mixed) "aac" else "none", "TITLE" to source.fileName.toString().substringBefore('.'), "WAIT" to wait.toString())))
    }
    private val link = SourceLink("https://example.org/sample", Website.OTHER)

    @Test fun batchRollbackRetryAndLogCleanupSurviveRestart() = runBlocking {
        val root = Files.createTempDirectory("levia-batch")
        try {
            val db = root.resolve("queue.db")
            val work = Files.createDirectory(root.resolve("work"))
            val source = Files.writeString(root.resolve("input"), "fixture")
            val pipeline = Pipeline(work, fixture(root, source, wait = true), WindowsFiles { root.resolve("out") })
            fun open() = TaskQueue(ProtectedTasks(WindowsTasks(db), WindowsProtection), pipeline, 1)
            fun execute(sql: String) = java.sql.DriverManager.getConnection("jdbc:sqlite:$db").use { connection ->
                connection.createStatement().use { it.execute(sql) }
            }
            val links = (1..3).map { "https://example.org/sample/$it" }
            open().use { queue ->
                val workspace = Workspace(this, queue)
                workspace.input(links.joinToString("\n"))
                execute("""CREATE TRIGGER reject_second BEFORE INSERT ON tasks
                    WHEN (SELECT COUNT(*) FROM tasks) = 1 BEGIN SELECT RAISE(ABORT, 'fixture'); END""")
                workspace.submit()
                val failed = withTimeout(10000) { workspace.panel.first { !it.submitting } }
                assertEquals(FailureCode.STORAGE, failed.problem)
                assertTrue(queue.states.value.isEmpty())
                WindowsTasks(db).use { assertTrue(it.load().isEmpty()) }
                assertTrue(work.toFile().listFiles()!!.isEmpty())

                execute("DROP TRIGGER reject_second")
                workspace.submit()
                withTimeout(10000) { workspace.panel.first { !it.submitting } }
                assertEquals(links.reversed(), queue.states.value.map { it.spec.source.url })
                for (state in queue.states.value) queue.stop(state.spec.id, true)
                val before = queue.states.value
                assertTrue(before.all { it.events.isNotEmpty() && it.stage == Stage.CANCELED })
                queue.clearEvents()
                val cleared = queue.states.value
                assertEquals(before.map { it.copy(events = emptyList(), revision = it.revision + 1) }, cleared)
                queue.clearEvents()
                assertEquals(cleared, queue.states.value)
            }
            WindowsTasks(db).use { table ->
                assertTrue(table.load().all { it.startsWith("v1:") && "example.org" !in it })
            }
            open().use { queue ->
                assertEquals(links.reversed(), queue.states.value.map { it.spec.source.url })
                assertTrue(queue.states.value.all { it.events.isEmpty() && it.stage == Stage.CANCELED })
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test fun mixedAudioWaitsAndPublishesSubtitleOnlyAfterConsent() = runBlocking {
        val root = Files.createTempDirectory("levia-consent")
        try {
            val original = root.resolve("sample.mp4")
            sample(original, "sound.mp4")
            val work = root.resolve("work")
            val saved = root.resolve("out")
            val pipeline = Pipeline(work, fixture(root, original, mixed = true), WindowsFiles { saved })
            TaskQueue(WindowsTasks(root.resolve("tasks.db")), pipeline, 1).use { queue ->
                val pending = queue.submit(link, DownloadOptions(quality = Quality.AUDIO, subtitle = SubtitleTrack("en", "vtt")))
                val normal = queue.submit(link)
                withTimeout(30000) { queue.states.first { rows ->
                    rows.any { it.spec.id == normal && it.stage == Stage.COMPLETED } &&
                        rows.any { it.spec.id == pending && it.failure == FailureCode.MIXED_AUDIO }
                } }
                assertFalse(Files.exists(work.resolve(pending).resolve("requested")))
                queue.retry(pending)
                assertEquals(Stage.PAUSED, queue.states.value.single { it.spec.id == pending }.stage)
                queue.retry(pending, confirmMixed = true)
                val result = withTimeout(30000) { queue.states.first { rows ->
                    rows.any { it.spec.id == pending && it.stage in setOf(Stage.COMPLETED, Stage.FAILED) }
                } }.single { it.spec.id == pending }
                assertEquals(Stage.COMPLETED, result.stage, result.failure?.name)
                assertEquals(listOf("sample.m4a", "sample.en.vtt"), result.artifacts.map { it.name })
                assertEquals(FileCheck.VERIFIED, pipeline.verify(result.artifacts))
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test fun legacyProtectedRecordsStayReadableAndLocalTasksCannotExecute() = runBlocking {
        val root = Files.createTempDirectory("levia-legacy")
        try {
            val pipeline = Pipeline(root.resolve("work"), components(root), WindowsFiles { root })
            fun table() = ProtectedTasks(WindowsTasks(root.resolve("state.db")), WindowsProtection)
            val stamp = TaskCreation(0, "UTC", "197001010000")
            val local = TaskSpec(java.util.UUID.randomUUID().toString(), SourceLink("old.mp4", Website.LOCAL),
                stamp, DownloadOptions(format = OutputFormat.WEBM))
            val artifact = Artifact("old.webm", "original.webm", 17, "a".repeat(64))
            val done = TaskState(local.copy(id = java.util.UUID.randomUUID().toString()), Stage.COMPLETED, artifacts = listOf(artifact))
            val network = local.copy(id = java.util.UUID.randomUUID().toString(), source = link)
            table().use { db ->
                for (state in listOf(done, TaskState(local, Stage.CONVERTING), TaskState(network, Stage.FAILED))) {
                    val json = """
                        {"spec":{"id":"${state.spec.id}","source":{"url":"${state.spec.source.url}",
                        "website":"${state.spec.source.website}"},"created":{"instantMillis":0,
                        "zoneId":"UTC","localFileBase":"197001010000"},"options":{"format":"WEBM",
                        "encoder":"CPU","gif":{"colors":64,"loops":2,"dither":"BAYER"},
                        "engine":{"values":{"THREADS":2}}}},"stage":"${state.stage}","softwareFallback":true,
                        "artifacts":${if (state == done) """[{"name":"old.webm","location":"original.webm","bytes":17,
                        "sha256":"${artifact.sha256}"}]""" else "[]"}}
                    """.trimIndent()
                    db.save(state.spec.id, json)
                }
            }
            repeat(2) {
                TaskQueue(table(), pipeline, 1).use { queue ->
                    val rows = queue.states.value.associateBy { it.spec.id }
                    assertEquals(done.artifacts, rows.getValue(done.spec.id).artifacts)
                    assertEquals(done.spec.created, rows.getValue(done.spec.id).spec.created)
                    assertEquals(Stage.COMPLETED, rows.getValue(done.spec.id).stage)
                    assertEquals(FailureCode.REMOVED, rows.getValue(local.id).failure)
                    assertEquals(listOf(Label.CANCEL), rows.getValue(local.id).actions())
                    assertTrue(rows.getValue(network.id).canReselect)
                    queue.retry(local.id)
                    assertEquals(Stage.PAUSED, queue.states.value.single { it.spec.id == local.id }.stage)
                }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test fun taskbarOnlyShowsKnownProgressForOneTransfer() {
        val task = TaskState(TaskSpec(java.util.UUID.randomUUID().toString(), SourceLink("clip.mp4", Website.LOCAL),
            TaskCreation(0, "UTC", "197001010000"), DownloadOptions()), Stage.DOWNLOADING, Progress(125, 500))
        assertEquals(25, listOf(task).queueActivity().shellProgress().value)
        assertEquals(java.awt.Taskbar.State.OFF, listOf(task.copy(stage = Stage.COMPLETED)).queueActivity().shellProgress().state)
        for (tasks in listOf(listOf(task, task), listOf(task.copy(stage = Stage.CONVERTING)),
            listOf(task.copy(progress = Progress(125))))) {
            assertEquals(java.awt.Taskbar.State.INDETERMINATE, tasks.queueActivity().shellProgress().state)
            assertNull(tasks.queueActivity().shellProgress().value)
        }
    }

    @Test fun pauseCancelAndRecoverInterruptedCopies() = runBlocking {
        val root = Files.createTempDirectory("levia-interruption")
        try {
            val original = Files.writeString(root.resolve("input"), "synthetic private source")
            val work = root.resolve("work")
            val pipeline = Pipeline(work, fixture(root, original, true), WindowsFiles { root.resolve("out") })
            suspend fun started(id: String) = withTimeout(10000) {
                while (!Files.exists(work.resolve(id).resolve("copy.part"))) delay(30)
            }
            fun queue() = TaskQueue(ProtectedTasks(WindowsTasks(root.resolve("state.db")), WindowsProtection), pipeline, 1)
            val interrupted = queue().use { queue ->
                val active = queue.submit(link)
                started(active)
                val waiting = queue.submit(link)
                assertEquals(Stage.QUEUED, queue.states.value.first().stage)
                queue.stop(waiting, true)
                assertEquals(Stage.CANCELED, queue.states.value.first().stage)
                queue.stop(active, false)
                assertEquals(Stage.PAUSED, queue.states.value.last().stage)
                assertTrue(Files.exists(work.resolve(active).resolve("copy.part")))
                Files.delete(work.resolve(active).resolve("copy.part"))
                queue.retry(active)
                started(active)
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
        val root = Files.createTempDirectory("levia-resume")
        try {
            val tools = components(root)
            val original = root.resolve("source.mp4")
            sample(original, "clip.mp4")
            val work = root.resolve("work")
            val destination = Files.writeString(root.resolve("blocked"), "file instead of folder")
            fun queue(): TaskQueue {
                val pipeline = Pipeline(work, fixture(root, original), WindowsFiles { destination })
                return TaskQueue(ProtectedTasks(WindowsTasks(root.resolve("queue.db")), WindowsProtection), pipeline, 1)
            }
            suspend fun TaskQueue.terminal() = withTimeout(30000) {
                states.first { it.single().stage in setOf(Stage.COMPLETED, Stage.FAILED) }.single()
            }
            val failed = queue().use {
                it.submit(link, DownloadOptions(format = OutputFormat.GIF))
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
        val work = Files.createTempDirectory("levia-storage")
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
    fun downloadPersistsHistoryAcrossReopenAndLeavesUserFilesAlone() = runBlocking {
        val work = Files.createTempDirectory("levia-history")
        try {
            val tools = components(work)
            val input = work.resolve("video.mp4")
            sample(input, "clip.mp4")
            val output = Files.createDirectory(work.resolve("saved"))
            val pipeline = Pipeline(work.resolve("work"), fixture(work, input), WindowsFiles { output })
            fun queue() = TaskQueue(ProtectedTasks(WindowsTasks(work.resolve("state.db")), WindowsProtection), pipeline, 2,
                DeviceClock(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)) { ZoneOffset.UTC })
            val state = queue().use { queue ->
                queue.submit(link, DownloadOptions(format = OutputFormat.GIF))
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
