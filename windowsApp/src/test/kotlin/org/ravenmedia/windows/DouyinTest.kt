// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

import java.nio.file.*
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.ravenmedia.core.*
import org.ravenmedia.local.*

class DouyinTest {
    @Test fun mixedAlbum() = runBlocking {
        val work = Files.createTempDirectory("levia-album")
        try {
            val project = Path.of(System.getProperty("raven.tools")).parent
            val image = project.resolve("artwork/raven.png")
            val tools = components(work).copy(bridge = project.resolve("fixtures/douyin_engine.py"),
                processes = windowsProcesses(mapOf(
                    "SystemRoot" to System.getenv("SystemRoot"), "RAVEN_TEST_ENGINE" to work.toString(),
                    "TEST_IMAGE" to image.toString(), "TEST_CLIP" to project.resolve("fixtures/media/sound.mp4").toString())))
            val publisher = WindowsFiles { work }
            val names = (1..12).map { async(Dispatchers.IO) { publisher.reserveAlbum("202612201145") } }.awaitAll()
            assertEquals(12, names.distinct().size)
            assertTrue("202612201145_11" in names)
            val path = work.resolve("cookie")
            val cookies = DouyinCookies(path, WindowsProtection)
            cookies.replace("sample=sentinel", false)
            assertFalse("sentinel" in Files.readAllBytes(path).decodeToString())
            val pipeline = Pipeline(work, tools, publisher, cookies)
            val table = WindowsTasks(work.resolve("queue.db"))
            TaskQueue(table, pipeline, 2).use { queue ->
                val workspace = Workspace(this, queue)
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
                workspace.submit()
                val states = withTimeout(60000) { queue.states.first { rows ->
                    rows.size == 3 && rows.all { it.stage == Stage.COMPLETED || it.stage == Stage.FAILED }
                } }.reversed()
                assertEquals(listOf(1, 3, 4), states.map { it.spec.options.mediaIndex })
                assertEquals(1, states.map { it.spec.options.albumDirectory }.distinct().size)
                assertEquals(listOf(null, null, FailureCode.VERIFICATION), states.map { it.failure })
                assertEquals("01.png", states[0].artifacts.single().name)
                assertEquals("03.mp4", states[1].artifacts.single().name)
                assertEquals(-1L, Files.mismatch(image, Path.of(states.first().artifacts.single().location)))
                assertFalse(table.load().any { "sentinel" in it || "douyinpic" in it })
                assertFalse("sentinel" in Diagnostics.preview(states, Client.WINDOWS, false, System.currentTimeMillis()))
                cookies.delete()
                queue.retry(states.last().spec.id)
                withTimeout(10000) { queue.states.first { it.first().failure == FailureCode.COOKIE_INVALID } }
            }
        } finally { work.toFile().deleteRecursively() }
        Unit
    }
}
