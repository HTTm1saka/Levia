// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import java.nio.file.*
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.leviamedia.core.*
import org.leviamedia.local.*

class DouyinTest {
    @Test fun browserFallbackReopensForPinnedTransfer() = runBlocking {
        val work = Files.createTempDirectory("levia-browser-test")
        try {
            val project = Path.of(System.getProperty("levia.tools")).parent
            val sample = project.resolve("fixtures/media/sound.mp4")
            var calls = 0
            val tools = components(work).copy(bridge = project.resolve("fixtures/douyin_engine.py"),
                browserPlayback = { id ->
                    assertEquals("321", id)
                    calls++
                    """{"uri":"sample123","src":"https://a.douyinvod.com/clip?token=sentinel","duration":1000,"width":320,"height":240}"""
                }, processes = windowsProcesses(mapOf(
                    "SystemRoot" to System.getenv("SystemRoot"), "LEVIA_TEST_ENGINE" to work.toString(),
                    "TEST_IMAGE" to sample.toString(), "TEST_CLIP" to sample.toString())))
            val table = WindowsTasks(work.resolve("queue.db"))
            TaskQueue(table, Pipeline(work, tools, WindowsFiles { work }), 1).use { queue ->
                val workspace = Workspace(this, queue)
                workspace.input("https://www.douyin.com/video/321")
                workspace.configure()
                val panel = withTimeout(30000) { workspace.panel.first { !it.loading } }
                assertEquals(Watermark.BROWSER, panel.item?.streams?.single()?.watermark)
                workspace.submit()
                val state = withTimeout(30000) { queue.states.first { it.singleOrNull()?.stage in
                    setOf(Stage.COMPLETED, Stage.FAILED) }.single() }
                assertEquals(Stage.COMPLETED, state.stage, state.failure.toString())
                assertEquals(2, calls)
                assertFalse(table.load().any { "sentinel" in it || "douyinvod" in it })
            }
        } finally { work.toFile().deleteRecursively() }
    }

    @Test fun failedLookupSurvivesRestartWithoutTask() = runBlocking {
        val work = Files.createTempDirectory("levia-lookup")
        try {
            val log = work.resolve("lookups.dat")
            val pipeline = Pipeline(work, components(work), WindowsFiles { work },
                DouyinCookies(work.resolve("missing"), WindowsProtection))
            fun open() = TaskQueue(WindowsTasks(work.resolve("queue.db")), pipeline, 1,
                appBuild = "0.2.0-beta+14", lookupLog = LookupLog(log, WindowsProtection))
            open().use { queue ->
                val workspace = Workspace(this, queue)
                workspace.input("https://www.douyin.com/video/123456789")
                for (web in listOf(false, true)) {
                    workspace.retryDouyin(web = web, cookie = true)
                    val panel = withTimeout(10000) { workspace.panel.first { !it.loading } }
                    assertEquals(FailureCode.COOKIE_INVALID, panel.problem)
                }
                workspace.input("")
                assertTrue(queue.states.value.isEmpty())
                assertEquals(2, queue.lookupFailures.size)
                assertFalse("COOKIE_INVALID" in Files.readAllBytes(log).decodeToString())
            }
            open().use { queue ->
                assertEquals(listOf(false, true), queue.lookupFailures.map { it.webParser })
                val report = Diagnostics.preview(queue.states.value, Client.ANDROID, true,
                    System.currentTimeMillis(), lookups = queue.lookupFailures)
                assertContains(report, "lookup DOUYIN FAILED RESOLVING error=COOKIE_INVALID")
                assertContains(report, "parser=web")
                assertFalse("/video/" in report)
                queue.clearEvents()
                assertTrue(queue.lookupFailures.isEmpty())
                assertFalse(Files.exists(log))
            }
            open().use { assertTrue(it.lookupFailures.isEmpty()) }
        } finally { work.toFile().deleteRecursively() }
    }

    @Test fun rollbackKeepsExistingAndPopulatedFoldersAndUsesOriginalDestination() {
        val root = Files.createTempDirectory("levia-claim")
        try {
            val date = "202612201145"
            var destination = root
            val publisher = WindowsFiles { destination }
            publisher.reserveAlbum(date).use { it.commit() }
            val folder = root.resolve("Douyin")
            publisher.reserveAlbum(date).use { reservation ->
                assertEquals("${date}_01", reservation.name)
                Files.writeString(folder.resolve(reservation.name).resolve("user.txt"), "keep")
            }
            publisher.reserveAlbum(date).use { reservation ->
                assertEquals("${date}_02", reservation.name)
                destination = root.resolve("new")
                Files.createDirectories(destination.resolve("Douyin").resolve(reservation.name))
            }
            assertTrue(Files.isDirectory(folder.resolve(date)))
            assertEquals("keep", Files.readString(folder.resolve("${date}_01/user.txt")))
            assertFalse(Files.exists(folder.resolve("${date}_02")))
            assertTrue(Files.isDirectory(destination.resolve("Douyin/${date}_02")))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test fun mixedAlbum() = runBlocking {
        val work = Files.createTempDirectory("levia-album")
        try {
            val project = Path.of(System.getProperty("levia.tools")).parent
            val image = project.resolve("artwork/levia.png")
            val tools = components(work).copy(bridge = project.resolve("fixtures/douyin_engine.py"),
                browserPlayback = { null },
                processes = windowsProcesses(mapOf(
                    "SystemRoot" to System.getenv("SystemRoot"), "LEVIA_TEST_ENGINE" to work.toString(),
                    "TEST_IMAGE" to image.toString(), "TEST_CLIP" to project.resolve("fixtures/media/sound.mp4").toString())))
            val publisher = WindowsFiles { work }
            val names = (1..12).map { async(Dispatchers.IO) {
                publisher.reserveAlbum("202612201145").use { it.commit(); it.name }
            } }.awaitAll()
            assertEquals(12, names.distinct().size)
            assertTrue("202612201145_11" in names)
            val path = work.resolve("cookie")
            val cookies = DouyinCookies(path, WindowsProtection)
            cookies.replace("sample=sentinel", false)
            assertFalse("sentinel" in Files.readAllBytes(path).decodeToString())
            val pipeline = Pipeline(work, tools, publisher, cookies)
            val db = work.resolve("queue.db")
            val table = WindowsTasks(db)
            val date = "202612201146"
            val clock = TaskClock { DeviceClock().now().copy(localFileBase = date) }
            TaskQueue(table, pipeline, 2, clock).use { queue ->
                val workspace = Workspace(this, queue)
                queue.detailedLog.value = true
                workspace.input("https://www.douyin.com/video/321")
                workspace.configure()
                val failed = withTimeout(30000) { workspace.panel.first { !it.loading } }
                assertEquals(FailureCode.PARSER, failed.problem)
                assertEquals(200, failed.requests.single().status)
                assertEquals("-", failed.requests.single().address)
                workspace.input("https://www.douyin.com/note/123")
                workspace.retryDouyin(cookie = true)
                val panel = withTimeout(30000) { workspace.panel.first { !it.loading } }
                assertNull(panel.problem)
                assertTrue(panel.item!!.album)
                workspace.submit()
                assertTrue(queue.states.value.isEmpty())
                workspace.selectPage()
                assertEquals(setOf(1, 3, 4), workspace.panel.value.selected.keys)
                workspace.selectPage()
                assertTrue(workspace.panel.value.selected.isEmpty())
                workspace.selectPage()
                java.sql.DriverManager.getConnection("jdbc:sqlite:$db").use { connection ->
                    connection.createStatement().use { sql ->
                        sql.execute("""CREATE TRIGGER reject_second BEFORE INSERT ON tasks
                            WHEN (SELECT COUNT(*) FROM tasks) = 1 BEGIN SELECT RAISE(ABORT, 'fixture'); END""")
                        workspace.submit()
                        val failed = withTimeout(10000) { workspace.panel.first { !it.submitting } }
                        assertEquals(FailureCode.STORAGE, failed.problem)
                        assertTrue(queue.states.value.isEmpty())
                        assertTrue(table.load().isEmpty())
                        assertFalse(Files.exists(work.resolve("Douyin/$date")))
                        sql.execute("DROP TRIGGER reject_second")
                    }
                }
                workspace.submit()
                val states = withTimeout(60000) { queue.states.first { rows ->
                    rows.size == 3 && rows.all { it.stage == Stage.COMPLETED || it.stage == Stage.FAILED }
                } }.reversed()
                assertEquals(listOf(1, 3, 4), states.map { it.spec.options.mediaIndex })
                assertEquals(listOf(date), states.map { it.spec.options.albumDirectory }.distinct())
                assertEquals(listOf(null, null, FailureCode.VERIFICATION), states.map { it.failure })
                assertTrue(states.all { task -> task.requests.any {
                    it.stage == Stage.DOWNLOADING && it.transport == "http" && it.status == 200 && it.address == "-"
                } }, states.joinToString { task ->
                    "${task.spec.options.mediaIndex}=" + task.requests.map { "${it.stage}/${it.transport}/${it.status}/redacted=${it.address == "-"}" }
                })
                assertEquals("01.png", states[0].artifacts.single().name)
                assertEquals("03.mp4", states[1].artifacts.single().name)
                assertEquals(-1L, Files.mismatch(image, Path.of(states.first().artifacts.single().location)))
                assertFalse(table.load().any { "sentinel" in it || "douyinpic" in it })
                assertFalse("sentinel" in Diagnostics.preview(states, Client.WINDOWS, false, System.currentTimeMillis()))
                cookies.delete()
                queue.retry(states.last().spec.id)
                withTimeout(10000) { queue.states.first { it.first().failure == FailureCode.COOKIE_INVALID } }

                workspace.input("分享 https://www.iesdouyin.com/share/slides/456/?from=share，复制")
                workspace.configure()
                val photos = withTimeout(30000) { workspace.panel.first { !it.loading } }
                assertNull(photos.problem)
                assertEquals(setOf(2), photos.selectable.keys)
                workspace.selectPage()
                workspace.submit()
                val photo = withTimeout(30000) { queue.states.first { tasks ->
                    tasks.size == 4 && tasks.first().stage in setOf(Stage.COMPLETED, Stage.FAILED)
                }.first() }
                assertEquals(Stage.COMPLETED, photo.stage)
                assertEquals("02.png", photo.artifacts.single().name)
                assertEquals(-1L, Files.mismatch(image, Path.of(photo.artifacts.single().location)))
            }
        } finally { work.toFile().deleteRecursively() }
        Unit
    }
}
