// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.windows

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.leviamedia.core.*
import org.leviamedia.local.*

class BiliCookieTest {
    @Test fun anonymousAndAccountPlayback() = runBlocking {
        val work = Files.createTempDirectory("levia-bili")
        try {
            val project = Path.of(System.getProperty("levia.tools")).parent
            val tools = components(work).copy(bridge = project.resolve("fixtures/bili_engine.py"),
                processes = windowsProcesses(mapOf("SystemRoot" to System.getenv("SystemRoot"),
                    "LEVIA_TEST_ENGINE" to work.toString(),
                    "TEST_CLIP" to project.resolve("fixtures/media/sound.mp4").toString())))
            val path = work.resolve("bilibili.dat")
            val cookies = SiteCookies(Website.BILIBILI, path, WindowsProtection)
            cookies.replace("synthetic", false)
            assertFalse("synthetic" in Files.readAllBytes(path).decodeToString())
            val table = WindowsTasks(work.resolve("queue.db"))
            val pipeline = Pipeline(work, tools, WindowsFiles { work }, cookies)
            val url = "https://www.bilibili.com/video/BV1234567890"
            TaskQueue(table, pipeline, 1).use { queue ->
                val home = Workspace(this, queue, preconnect = true)
                suspend fun preview(height: Int) {
                    val panel = withTimeout(30000) { home.panel.first { !it.loading } }
                    assertNull(panel.problem)
                    assertEquals(height, panel.item!!.select(panel.options).first().height)
                }
                home.input(url)
                preview(1080)
                home.biliIdentity(true)
                preview(2160)
                home.biliIdentity(false)
                preview(1080)
                home.biliIdentity(true)
                preview(2160)
                home.submit()
                suspend fun completed(count: Int) {
                    val state = withTimeout(60000) { queue.states.first { rows ->
                        rows.size == count && rows.all { it.stage in setOf(Stage.COMPLETED, Stage.FAILED) }
                    }.first() }
                    assertEquals(Stage.COMPLETED, state.stage, state.failure?.name)
                    assertTrue(state.spec.options.useCookie)
                    assertFalse(table.load().any { "synthetic" in it || "SESSDATA" in it })
                }
                completed(1)
                home.preset(Website.BILIBILI, SitePreset(action = Reception.QUICK, useBiliCookie = true))
                home.receive(url)
                completed(2)
                cookies.delete()
                home.input(url)
                val missing = withTimeout(10000) { home.panel.first { !it.loading } }
                assertEquals(FailureCode.COOKIE_INVALID, missing.problem)
                home.biliIdentity(false)
                preview(1080)
                home.cancelPreview()
            }
        } finally { work.toFile().deleteRecursively() }
    }
}
